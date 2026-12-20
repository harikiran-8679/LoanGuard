package com.yukthi.loanguard

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.res.stringResource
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
import com.yukthi.loanguard.ui.theme.SecondaryButton
import androidx.compose.material3.Button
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
fun WhatToDoButton(onEvidence: () -> Unit, primary: Boolean = false) {
    var open by remember { mutableStateOf(false) }
    // Day 8: the main action on a High risk or Be careful result is a filled button.
    if (primary) {
        Button(onClick = { open = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Text(stringResource(R.string.wtd_button), fontWeight = FontWeight.SemiBold)
        }
    } else {
        SecondaryButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text(stringResource(R.string.wtd_button))
        }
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
    var failed by remember { mutableStateOf(false) }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TextButton(onClick = onClose) { Text(stringResource(R.string.wtd_close)) }
            Text(stringResource(R.string.wtd_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.wtd_body), style = MaterialTheme.typography.bodyMedium)
            for (situation in Situation.entries) {
                val on = situation in selected
                fun toggle() {
                    selected = if (on) selected - situation else selected + situation
                }
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .toggleable(value = on, role = Role.Checkbox, onValueChange = { toggle() }),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = on, onCheckedChange = null, modifier = Modifier.padding(12.dp))
                    Text(stringResource(Localized.situationRes(situation)))
                }
            }
            for (step in safetySteps(selected)) {
                FindingRow(Localized.step(resources(), step), MaterialTheme.colorScheme.primary)
                when (step.link) {
                    StepLink.APP_SETTINGS -> TextButton(onClick = {
                        failed = !openFirstScreen(
                            context,
                            Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS),
                            Intent(Settings.ACTION_SETTINGS)
                        )
                    }) { Text(stringResource(R.string.wtd_open_app_settings)) }
                    StepLink.EVIDENCE -> TextButton(onClick = onEvidence) { Text(stringResource(R.string.wtd_go_evidence)) }
                    StepLink.NONE -> Unit
                }
            }
            if (failed) Text(stringResource(R.string.wtd_app_settings_failed), style = MaterialTheme.typography.bodySmall)
            Text(
                stringResource(R.string.wtd_footer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
