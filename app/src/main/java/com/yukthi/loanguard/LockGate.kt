package com.yukthi.loanguard

import android.content.Intent
import android.provider.Settings
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle

private val userClosedPrompt = setOf(
    BiometricPrompt.ERROR_USER_CANCELED,
    BiometricPrompt.ERROR_NEGATIVE_BUTTON,
    BiometricPrompt.ERROR_CANCELED
)

@Composable
private fun CardColumn(content: @Composable () -> Unit) {
    Column(
        Modifier.padding(horizontal = 20.dp, vertical = 12.dp).fillMaxWidth()
            .clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) { content() }
}

/** Everything shown while locked. No record text is composed here. */
@Composable
fun LockCard(activity: FragmentActivity) {
    val context = LocalContext.current
    var message by remember { mutableStateOf<String?>(null) }
    // Created during composition so the callback is attached again after a rotation.
    val prompt = remember(activity) {
        BiometricPrompt(
            activity, ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    EvidenceLock.authenticated()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    message = if (errorCode in userClosedPrompt) null else errString.toString()
                }
            }
        )
    }
    CardColumn {
        Text("Your evidence is locked", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text("Threats are still being saved while this is locked.", style = MaterialTheme.typography.bodyMedium)
        Button(
            onClick = {
                message = null
                val allowed = EvidenceLock.authenticators(context) ?: return@Button
                if (!activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@Button
                try {
                    prompt.authenticate(
                        BiometricPrompt.PromptInfo.Builder()
                            .setTitle("Unlock your evidence")
                            .setAllowedAuthenticators(allowed)
                            .build()
                    )
                } catch (e: Exception) {
                    message = "Could not show the unlock screen."
                }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = RoundedCornerShape(14.dp)
        ) { Text("Unlock", fontWeight = FontWeight.SemiBold) }
        message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
fun NoScreenLockCard() {
    val context = LocalContext.current
    var message by remember { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "This phone has no screen lock, so evidence is not protected from someone who picks it up.",
            style = MaterialTheme.typography.bodyMedium
        )
        OutlinedButton(
            onClick = {
                message = if (openFirstScreen(context, Intent(Settings.ACTION_SECURITY_SETTINGS))) null
                else "Open the phone's Settings and set a screen lock."
            },
            shape = RoundedCornerShape(14.dp)
        ) { Text("Open security settings") }
        message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
}
