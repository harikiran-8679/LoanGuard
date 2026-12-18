package com.yukthi.loanguard

import android.content.Intent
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
import com.yukthi.loanguard.core.LinkAnalyzer
import com.yukthi.loanguard.core.RbiDirectory
import com.yukthi.loanguard.core.RiskLevel
import com.yukthi.loanguard.core.RiskResult
import com.yukthi.loanguard.ui.theme.LoanGuardTheme
import com.yukthi.loanguard.ui.theme.riskBg
import com.yukthi.loanguard.ui.theme.riskFg

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Text shared from WhatsApp/SMS/browser via the system share sheet.
        val shared: String = if (intent?.action == Intent.ACTION_SEND) {
            intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        } else ""
        setContent {
            LoanGuardTheme {
                LoanGuardApp(sharedText = shared)
            }
        }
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
fun LoanGuardApp(sharedText: String) {
    val context = LocalContext.current
    val directory = remember { DirectoryLoader.load(context) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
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
                0 -> LinkGuardScreen(directory, sharedText)
                1 -> DeviceScanScreen(directory)
                else -> EvidenceScreen()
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
        Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
fun LinkGuardScreen(directory: RbiDirectory, initialText: String) {
    var text by remember { mutableStateOf(initialText) }
    var result by remember {
        mutableStateOf<RiskResult?>(if (initialText.isNotBlank()) LinkAnalyzer.analyze(initialText, directory) else null)
    }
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
            onValueChange = { text = it },
            modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp),
            shape = RoundedCornerShape(16.dp),
            placeholder = { Text("Paste message or link here") }
        )
        Button(
            onClick = { result = LinkAnalyzer.analyze(text, directory) },
            enabled = text.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(14.dp)
        ) { Text("Check", fontWeight = FontWeight.SemiBold) }
        if (text.isNotBlank() || result != null) {
            TextButton(onClick = { text = ""; result = null }) { Text("Clear") }
        }
        val r = result
        if (r != null) {
            if (r.loanRelated) ResultCard(r) else NotLoanCard()
        }
        Text(
            "RBI directory snapshot: ${directory.entries.size} apps loaded",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// ---------------------------------------------------------------- Device Scan

@Composable
fun DeviceScanScreen(directory: RbiDirectory) {
    val context = LocalContext.current
    var reports by remember { mutableStateOf<List<AppReport>?>(null) }
    var scanning by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                "Scan this phone",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                "Looks only at the app list, where each app came from, and its permissions. Never app contents.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                enabled = !scanning,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(14.dp),
                onClick = {
                    scanning = true
                    Thread {
                        val found = try {
                            AppRiskScorer.scan(InstalledAppsReader.read(context), directory)
                        } catch (e: Exception) {
                            emptyList()
                        }
                        reports = found
                        scanning = false
                    }.start()
                }
            ) { Text(if (scanning) "Scanning..." else "Scan", fontWeight = FontWeight.SemiBold) }
        }
        val list = reports
        if (list != null) {
            if (list.isEmpty()) {
                Text(
                    "No loan-type or risky apps found. This does not prove the phone is safe.",
                    modifier = Modifier.padding(horizontal = 20.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(list) { r -> AppCard(r) }
            }
        }
    }
}

// ---------------------------------------------------------------- shared pieces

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
fun AppCard(r: AppReport) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(r.app.label, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(riskBg(r.result.level)).padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    "${levelWord(r.result.level)} \u00B7 ${r.result.score}",
                    style = MaterialTheme.typography.labelMedium,
                    color = riskFg(r.result.level)
                )
            }
        }
        Text(r.app.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        for (f in r.result.findings) {
            FindingRow(f.explanation, if (f.points > 0) riskFg(r.result.level) else MaterialTheme.colorScheme.outline, small = true)
        }
    }
}
