package com.yukthi.loanguard

import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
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
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.layout.FlowRow
import com.yukthi.loanguard.core.ShieldState
import androidx.compose.material3.MaterialTheme
import com.yukthi.loanguard.ui.theme.SecondaryButton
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
import com.yukthi.loanguard.core.RbiDirectory
import com.yukthi.loanguard.core.ResultSummary
import com.yukthi.loanguard.core.OcrText
import com.yukthi.loanguard.core.Verdict
import com.yukthi.loanguard.core.ReasonCategory
import androidx.annotation.StringRes
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription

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
        // Day 9: decided on every create, before any screen can change a setting. A first run is marked in progress
        // here, so a language or access change made in the guide never makes it look like an existing user.
        val firstRun = OnboardingStore.flow(this).start(OnboardingStore.signals(this))
        // A share launch goes straight to the shared content; the guide is not marked done and shows next time.
        val startGuide = firstRun && shared == null && sharedImage == null
        setContent {
            LoanGuardTheme {
                LoanGuardApp(
                    shared = shared, onSharedUsed = { shared = null },
                    sharedImage = sharedImage, onSharedImageUsed = { sharedImage = null },
                    startGuide = startGuide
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
fun LoanGuardApp(
    shared: String?, onSharedUsed: () -> Unit, sharedImage: Uri?, onSharedImageUsed: () -> Unit, startGuide: Boolean = false
) {
    val context = LocalContext.current
    val rbi = remember { DirectoryLoader.load(context) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    // Day 9: the setup guide (none, first run, or reopened from the menu) and its step. Saved, so rotation, a language
    // switch and process death return to the same step.
    var guide by rememberSaveable { mutableIntStateOf(if (startGuide) GUIDE_FIRST_RUN else GUIDE_NONE) }
    var guideStep by rememberSaveable { mutableIntStateOf(1) }
    var watchChanges by remember { mutableIntStateOf(0) }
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
            guide = GUIDE_NONE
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
            guide = GUIDE_NONE
            setText(shared)
            textOcr = null
            checked = text
            checkedOcr = null
            EvidenceLock.lock()
            tab = 0
            onSharedUsed()
        }
    }
    if (guide != GUIDE_NONE) {
        OnboardingScreen(guide == GUIDE_FIRST_RUN, guideStep, onStep = { guideStep = it }) { openEvidence ->
            // Only the first run marks setup done; a reopened guide changes no flag.
            if (guide == GUIDE_FIRST_RUN) OnboardingStore.flow(context).finish()
            guide = GUIDE_NONE
            guideStep = 1
            if (openEvidence) tab = 2
        }
        return
    }
    val shield = rememberShieldState(tab to watchChanges)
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
            Header(shield, onChooseApps = { tab = 2 }, onSetupGuide = {
                guideStep = 1
                guide = GUIDE_REVISIT
            })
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
                else -> EvidenceScreen(rbi.directory, onWatchChanged = { watchChanges++ })
            }
        }
    }
}

private const val GUIDE_NONE = 0
private const val GUIDE_FIRST_RUN = 1
private const val GUIDE_REVISIT = 2

@Composable
fun Header(shield: ShieldState, onChooseApps: () -> Unit, onSetupGuide: () -> Unit) {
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
            LanguageButton(onSetupGuide)
        }
        // Wraps instead of clipping at large font sizes.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Pill(stringResource(R.string.header_offline))
            ShieldChip(shield, onChooseApps)
        }
    }
}

/** Each language is always shown in its own script. */
@Composable
fun LanguageButton(onSetupGuide: (() -> Unit)? = null) {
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
            // Day 9: reopens the three setup steps without changing any setting or data.
            if (onSetupGuide != null) {
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.setup_guide)) },
                    onClick = {
                        open = false
                        onSetupGuide()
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
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(8.dp).height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Equal cells of equal height, so a two-line label does not make its neighbours look misaligned.
            TabPill(stringResource(R.string.tab_link_guard), selected == 0, { onSelect(0) }, Modifier.weight(1f).fillMaxHeight())
            TabPill(stringResource(R.string.tab_device_scan), selected == 1, { onSelect(1) }, Modifier.weight(1f).fillMaxHeight())
            TabPill(stringResource(R.string.tab_evidence), selected == 2, { onSelect(2) }, Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable
fun TabPill(label: String, active: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val bg = if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    val fg = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier.heightIn(min = 56.dp).clip(RoundedCornerShape(14.dp)).background(bg)
            .selectable(selected = active, role = Role.Tab, onClick = onClick).padding(horizontal = 4.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        // Day 8: body size at every font scale. Long labels (Hindi, Telugu, 200%) wrap and the bar grows taller;
        // the label never shrinks.
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = fg,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            textAlign = TextAlign.Center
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
    // Day 8: picture text is analysed with its line wraps joined and a misread rupee sign restored (OcrText). The text
    // shown, edited and saved as evidence stays exactly as read.
    val result = remember(checked, checkedOcr) {
        checked?.let { LinkAnalyzer.analyze(if (checkedOcr != null) OcrText.forAnalysis(it) else it, rbi.directory) }
    }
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
            val resultView = OcrResult.view(if (r.loanRelated) r.level else RiskLevel.LOW, checkedOcr)
            ResultCard(r, resultView, rbi.directory, onEvidence)
            if (r.level == RiskLevel.HIGH && checked != null) SaveAsEvidence(checked)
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
    SecondaryButton(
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
                    // Day 8 D2: a summary first, then the apps that need attention, High risk first.
                    val attention = reports.orEmpty().count { it.verdict == AppVerdict.HIGH || it.verdict == AppVerdict.CAREFUL }
                    if (reports != null && attention > 0) {
                        Text(
                            stringResource(R.string.scan_attention, attention), style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.semantics { heading() }
                        )
                    }
                    DirectoryNote(rbi)
                    var about by rememberSaveable { mutableStateOf(false) }
                    Expander(stringResource(R.string.scan_about), about) { about = !about }
                    if (about) ScanLimits()
                }
            }
            val all = reports.orEmpty()
            val order = listOf(AppVerdict.HIGH, AppVerdict.CAREFUL, AppVerdict.LOW)
            val main = all.filter { it.verdict != AppVerdict.REVIEW_PERMISSIONS }
                .sortedWith(compareBy<AppReport> { order.indexOf(it.verdict) }.thenByDescending { it.result.score })
            items(main) { r -> AppCard(r, rbi, onEvidence) }
            val review = all.filter { it.verdict == AppVerdict.REVIEW_PERMISSIONS }
            if (review.isNotEmpty()) {
                item {
                    var showReview by rememberSaveable { mutableStateOf(false) }
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Expander(stringResource(R.string.scan_review_group, review.size), showReview) { showReview = !showReview }
                        if (showReview) for (r in review) AppCard(r, rbi, onEvidence)
                    }
                }
            }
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


/**
 * Day 8 D1: the result in seconds. Default view: the verdict (large, with a shape and a word, never colour alone), one
 * fixed sentence, and for High risk and Be careful the main action. Everything technical is under "Why this result?".
 * "No obvious warning signs" uses neutral colours, never the green of "safe".
 */
@Composable
fun ResultCard(result: RiskResult, view: ResultView, directory: RbiDirectory?, onEvidence: () -> Unit) {
    val verdict = ResultSummary.verdict(result, view)
    val level = when (verdict) {
        Verdict.HIGH_RISK -> RiskLevel.HIGH
        Verdict.BE_CAREFUL -> RiskLevel.MEDIUM
        else -> null
    }
    val fg = level?.let { riskFg(it) } ?: MaterialTheme.colorScheme.onSurface
    val bg = level?.let { riskBg(it) } ?: MaterialTheme.colorScheme.surfaceVariant
    val title = stringResource(verdictRes(verdict))
    val reason = ResultSummary.mainReason(result, verdict)?.let { stringResource(reasonRes(it)) }
    val explanation = when (verdict) {
        Verdict.HIGH_RISK -> reason?.let { stringResource(R.string.explain_high, it) } ?: stringResource(R.string.explain_high_plain)
        Verdict.BE_CAREFUL -> reason?.let { stringResource(R.string.explain_careful, it) } ?: stringResource(R.string.explain_careful_plain)
        Verdict.UNABLE_TO_ASSESS -> stringResource(R.string.explain_unable)
        // Day 10 (F): a link sign is named in plain words; otherwise the main kind of sign. Never "no obvious".
        Verdict.WEAK_SIGNALS -> ResultSummary.weakLinkSign(result, verdict)?.let {
            stringResource(R.string.explain_weak_link, stringResource(weakLinkRes(it)))
        } ?: reason?.let { stringResource(R.string.explain_weak, it) } ?: stringResource(R.string.explain_weak_plain)
        Verdict.NO_OBVIOUS_SIGNS -> stringResource(
            when {
                view == ResultView.OCR_NO_SIGNS -> R.string.explain_no_signs_ocr
                !result.loanRelated -> R.string.explain_no_signs_not_loan
                else -> R.string.explain_no_signs
            }
        )
    }
    val fromPicture = view != ResultView.NORMAL
    var open by remember(result) { mutableStateOf(ResultSummary.DETAILS_OPEN_BY_DEFAULT) }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(bg).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Announced as one phrase: "High risk. <explanation>".
        Column(
            Modifier.fillMaxWidth().clearAndSetSemantics { heading(); contentDescription = "$title. $explanation" },
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                VerdictMark(verdict, fg)
                Text(title, style = MaterialTheme.typography.headlineLarge, color = fg, modifier = Modifier.weight(1f))
            }
            Text(explanation, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
        }
        if (fromPicture) {
            Text(stringResource(R.string.lg_ocr_note), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        }
        if (ResultSummary.hasMainAction(verdict)) {
            WhatToDoButton(onEvidence, primary = true)
            ProtectionModeButton(directory, onEvidence)
        }
        if (verdict == Verdict.HIGH_RISK) {
            // Fixed advice only. The message and its reasons (which can quote a link or a name) are never spoken.
            ListenButton(listOf(stringResource(R.string.level_high), stringResource(R.string.advice_high)))
        }
        Expander(stringResource(R.string.why_title), open) { open = !open }
        if (open) {
            if (level != null || result.loanRelated) {
                Text(stringResource(Localized.adviceRes(level ?: RiskLevel.LOW)), style = MaterialTheme.typography.bodyMedium)
            }
            for (f in result.findings) {
                FindingRow(Localized.finding(resources(), f, verdict), if (f.points > 0) fg else MaterialTheme.colorScheme.outline)
            }
            Text(stringResource(R.string.lg_technical_score, result.score), style = MaterialTheme.typography.bodyMedium)
            ScoreBar(result.score / 100f, if (level != null) fg else MaterialTheme.colorScheme.outline)
            Text(stringResource(R.string.lg_signals_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@StringRes
fun verdictRes(v: Verdict): Int = when (v) {
    Verdict.HIGH_RISK -> R.string.level_high
    Verdict.BE_CAREFUL -> R.string.level_medium
    Verdict.NO_OBVIOUS_SIGNS -> R.string.verdict_no_signs
    Verdict.WEAK_SIGNALS -> R.string.verdict_weak
    Verdict.UNABLE_TO_ASSESS -> R.string.verdict_unable
}

/** Day 10 (F): what is wrong with the link, in plain words, for the weak heading. */
@StringRes
fun weakLinkRes(code: String): Int = when (code) {
    "PLAIN_HTTP" -> R.string.weak_link_http
    "ODD_TLD" -> R.string.weak_link_odd
    else -> R.string.weak_link_hidden
}

@StringRes
fun reasonRes(c: ReasonCategory): Int = when (c) {
    ReasonCategory.FEE_FIRST -> R.string.reason_fee_first
    ReasonCategory.APP_FILE -> R.string.reason_app_file
    ReasonCategory.CODE_OR_PIN -> R.string.reason_code_or_pin
    ReasonCategory.REMOTE_CONTROL -> R.string.reason_remote_control
    ReasonCategory.CONTACTS -> R.string.reason_contacts
    ReasonCategory.RISKY_LINK -> R.string.reason_risky_link
    ReasonCategory.FALSE_CLAIM -> R.string.reason_false_claim
    ReasonCategory.LENDER_UNCLEAR -> R.string.reason_lender_unclear
    ReasonCategory.PRESSURE -> R.string.reason_pressure
}

/** A shape and a symbol for each verdict, so the result never depends on colour alone. Decorative for TalkBack. */
@Composable
fun VerdictMark(verdict: Verdict, color: Color) {
    val (shape, symbol) = when (verdict) {
        Verdict.HIGH_RISK -> GenericShape { size, _ ->
            moveTo(size.width / 2f, 0f); lineTo(size.width, size.height); lineTo(0f, size.height); close()
        } to "!"
        Verdict.BE_CAREFUL -> CircleShape to "!"
        Verdict.NO_OBVIOUS_SIGNS -> RoundedCornerShape(8.dp) to "i"
        Verdict.WEAK_SIGNALS -> RoundedCornerShape(8.dp) to "!"
        Verdict.UNABLE_TO_ASSESS -> RoundedCornerShape(8.dp) to "?"
    }
    Box(
        Modifier.size(40.dp).clip(shape).background(color).clearAndSetSemantics {},
        contentAlignment = if (verdict == Verdict.HIGH_RISK) Alignment.BottomCenter else Alignment.Center
    ) {
        Text(symbol, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.surface)
    }
}

/** A 48 dp row that opens and closes details; TalkBack hears its expanded or collapsed state. */
@Composable
fun Expander(label: String, open: Boolean, onToggle: () -> Unit) {
    val state = stringResource(if (open) R.string.state_expanded else R.string.state_collapsed)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onToggle)
            .semantics { stateDescription = state }
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
        Text(if (open) "\u25B2" else "\u25BC", color = MaterialTheme.colorScheme.primary, modifier = Modifier.clearAndSetSemantics {})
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

/**
 * Day 8 D2: one compact row per app: name, verdict word with its shape, one-line reason, Review button. The package,
 * installer, warning signs with their points, access and directory identity are under "Details". No score in the row.
 */
@Composable
fun AppCard(r: AppReport, rbi: DirectoryLoad, onEvidence: () -> Unit) {
    // "Review permissions" and a low result are information, so they carry no warning colour.
    val warning = r.verdict == AppVerdict.HIGH || r.verdict == AppVerdict.CAREFUL
    val accent = if (warning) riskFg(r.result.level) else MaterialTheme.colorScheme.outline
    val word = stringResource(
        when (r.verdict) {
            AppVerdict.HIGH -> R.string.level_high
            AppVerdict.CAREFUL -> R.string.level_medium
            AppVerdict.REVIEW_PERMISSIONS -> R.string.scan_review_permissions
            AppVerdict.LOW -> R.string.verdict_no_signs
        }
    )
    val res = resources()
    // The one-line reason: the sign with the most points, else the permission-mix note, else the first access line.
    val top = r.result.findings.filter { it.points > 0 }.maxByOrNull { it.points }
        ?: r.result.findings.firstOrNull { it.code == "PERMISSION_COMBO" }
    val reason = top?.let { Localized.finding(res, it) } ?: r.exposure.firstOrNull()?.let { Localized.exposure(res, it) }
    var details by remember(r.app.packageName) { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) { heading() },
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(r.app.label, style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                AppVerdictMark(r.verdict, accent)
                Text(word, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold,
                    color = if (warning) riskFg(r.result.level) else MaterialTheme.colorScheme.onSurface)
            }
        }
        reason?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (r.result.score > 0 || r.verdict == AppVerdict.REVIEW_PERMISSIONS) {
            val context = LocalContext.current
            var failed by remember { mutableStateOf(false) }
            SecondaryButton(
                onClick = {
                    failed = !openFirstScreen(
                        context,
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", r.app.packageName, null))
                    )
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) { Text(stringResource(R.string.scan_review_app)) }
            if (failed) Text(stringResource(R.string.scan_review_failed), style = MaterialTheme.typography.bodySmall)
        }
        if (r.verdict == AppVerdict.HIGH) ProtectionModeButton(rbi.directory, onEvidence, r.app)
        Expander(stringResource(R.string.scan_details), details) { details = !details }
        if (details) {
            Text(r.app.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            // The installer finding already says where an unknown or other-installer app came from; do not say it twice.
            if (r.indicators.none { it.code.startsWith("INSTALLER_") }) Text(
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
                    val line = Localized.finding(res, f)
                    FindingRow(
                        if (f.points > 0) stringResource(R.string.points_suffix, line, f.points) else line,
                        if (f.points > 0) accent else MaterialTheme.colorScheme.outline, small = true
                    )
                }
            }
            if (r.exposure.isNotEmpty()) {
                CardHeading(stringResource(R.string.scan_what_access))
                for (e in r.exposure) {
                    val line = Localized.exposure(res, e)
                    FindingRow(if (e.points > 0) stringResource(R.string.points_suffix, line, e.points) else line, if (e.points > 0) accent else MaterialTheme.colorScheme.outline, small = true)
                }
            }
            Localized.identity(res, r)?.let {
                CardHeading(stringResource(R.string.scan_rbi_directory))
                FindingRow(it, MaterialTheme.colorScheme.outline, small = true)
            }
        }
    }
}

/** The same shapes as the Link Guard verdicts, smaller. Decorative: the verdict word is next to it. */
@Composable
fun AppVerdictMark(verdict: AppVerdict, color: Color) {
    val (shape, symbol) = when (verdict) {
        AppVerdict.HIGH -> GenericShape { size, _ ->
            moveTo(size.width / 2f, 0f); lineTo(size.width, size.height); lineTo(0f, size.height); close()
        } to "!"
        AppVerdict.CAREFUL -> CircleShape to "!"
        AppVerdict.REVIEW_PERMISSIONS -> RoundedCornerShape(6.dp) to "i"
        AppVerdict.LOW -> RoundedCornerShape(6.dp) to "i"
    }
    Box(
        Modifier.size(28.dp).clip(shape).background(color).clearAndSetSemantics {},
        contentAlignment = if (verdict == AppVerdict.HIGH) Alignment.BottomCenter else Alignment.Center
    ) {
        Text(symbol, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.surface)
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
