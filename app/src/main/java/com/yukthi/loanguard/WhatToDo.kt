package com.yukthi.loanguard

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yukthi.loanguard.core.Situation
import com.yukthi.loanguard.core.StepLink
import com.yukthi.loanguard.core.safetySteps

/** A button that opens the guidance. [onEvidence] takes the user to the Evidence tab. */
@Composable
fun WhatToDoButton(onEvidence: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
        Text("What to do now")
    }
    if (open) {
        Dialog(onDismissRequest = { open = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            WhatToDo(onClose = { open = false }, onEvidence = { open = false; onEvidence() })
        }
    }
}

@Composable
private fun WhatToDo(onClose: () -> Unit, onEvidence: () -> Unit) {
    val context = LocalContext.current
    var selected by remember { mutableStateOf(emptySet<Situation>()) }
    var message by remember { mutableStateOf<String?>(null) }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TextButton(onClick = onClose) { Text("Close") }
            Text("What to do now", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text("Tick what happened. Nothing you tick is saved.", style = MaterialTheme.typography.bodyMedium)
            for (situation in Situation.entries) {
                val on = situation in selected
                fun toggle() {
                    selected = if (on) selected - situation else selected + situation
                }
                Row(Modifier.fillMaxWidth().clickable { toggle() }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = on, onCheckedChange = { toggle() })
                    Text(situation.label)
                }
            }
            for (step in safetySteps(selected)) {
                FindingRow(step.text, MaterialTheme.colorScheme.primary)
                when (step.link) {
                    StepLink.APP_SETTINGS -> TextButton(onClick = {
                        val opened = openFirstScreen(
                            context,
                            Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS),
                            Intent(Settings.ACTION_SETTINGS)
                        )
                        message = if (opened) null else "Open the phone's Settings, then Apps."
                    }) { Text("Open app settings") }
                    StepLink.EVIDENCE -> TextButton(onClick = onEvidence) { Text("Go to Evidence") }
                    StepLink.NONE -> Unit
                }
            }
            message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            Text(
                "Guidance, not legal advice. These steps can help; they cannot undo a payment.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
