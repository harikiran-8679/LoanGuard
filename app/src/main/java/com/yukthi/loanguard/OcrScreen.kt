package com.yukthi.loanguard

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.yukthi.loanguard.core.Ocr
import com.yukthi.loanguard.core.OcrLanguage
import java.io.File

/** One image to read. [cameraFile] is this app's own temporary photo, deleted right after reading. */
class OcrSession(val uri: Uri, val cameraFile: File?)

/** Buttons on the first tab to read a screenshot or a photo. */
@Composable
fun ReadImageCard(onImage: (OcrSession) -> Unit, retake: Int) {
    val context = LocalContext.current
    // Only the path is kept across rotation, so the photo can be found and deleted.
    var pendingPhoto by rememberSaveable { mutableStateOf<String?>(null) }
    var cameraFailed by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onImage(OcrSession(uri, null))
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val file = pendingPhoto?.let { File(it) }
        pendingPhoto = null
        if (file == null) return@rememberLauncherForActivityResult
        if (ok && file.length() > 0) {
            onImage(OcrSession(FileProvider.getUriForFile(context, "${context.packageName}.files", file), file))
        } else {
            file.delete()
        }
    }
    fun takePhoto() {
        cameraFailed = false
        val file = File(OcrEngine.cameraDir(context), "photo-${System.currentTimeMillis()}.jpg")
        try {
            pendingPhoto = file.absolutePath
            camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.files", file))
        } catch (e: Exception) {
            pendingPhoto = null
            file.delete()
            cameraFailed = true
        }
    }
    // "Take the photo again" from the preview.
    var handled by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(retake) {
        if (retake > handled) {
            handled = retake
            takePhoto()
        }
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(stringResource(R.string.ocr_section_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(stringResource(R.string.ocr_section_body), style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                modifier = Modifier.weight(1f).heightIn(min = 52.dp)
            ) { Text(stringResource(R.string.ocr_pick)) }
            OutlinedButton(
                onClick = { takePhoto() },
                modifier = Modifier.weight(1f).heightIn(min = 52.dp)
            ) { Text(stringResource(R.string.ocr_camera)) }
        }
        if (cameraFailed) Text(stringResource(R.string.ocr_camera_failed), style = MaterialTheme.typography.bodySmall)
        Text(
            stringResource(R.string.ocr_telugu_note),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private sealed interface OcrState {
    data object Reading : OcrState
    data class Done(val text: String, val weak: Boolean) : OcrState
    data class Error(val error: OcrError) : OcrState
}

/**
 * Reads the image, then shows the text for the user to check and edit. Nothing is analysed or saved until the user
 * taps Analyse. The text is held in memory only (not in saved screen state).
 */
@Composable
fun OcrDialog(session: OcrSession, onAnalyse: (String) -> Unit, onClose: () -> Unit, onRetake: () -> Unit) {
    val context = LocalContext.current
    var language by remember { mutableStateOf(OcrLanguage.AUTO) }
    var run by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<OcrState>(OcrState.Reading) }
    var text by remember { mutableStateOf("") }
    // A camera photo is deleted after its first reading, so it is read once.
    val canReRead = session.cameraFile == null

    LaunchedEffect(run) {
        state = OcrState.Reading
        val deleteAfter = if (run == 0) session.cameraFile else null
        state = when (val out = OcrEngine.read(context, session.uri, language, deleteAfter)) {
            is OcrOutcome.Read -> {
                text = out.choice.text
                OcrState.Done(out.choice.text, Ocr.isWeak(out.choice.text))
            }
            is OcrOutcome.Failed -> OcrState.Error(out.error)
        }
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(stringResource(R.string.ocr_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(
                    stringResource(R.string.ocr_not_kept),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(stringResource(R.string.ocr_language), style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((lang, label) in listOf(
                        OcrLanguage.AUTO to R.string.ocr_lang_auto,
                        OcrLanguage.ENGLISH to R.string.ocr_lang_english,
                        OcrLanguage.HINDI to R.string.ocr_lang_hindi
                    )) {
                        FilterChip(
                            selected = language == lang,
                            onClick = { language = lang },
                            label = { Text(stringResource(label)) }
                        )
                    }
                }
                Text(
                    stringResource(if (canReRead) R.string.ocr_language_rescan else R.string.ocr_language_retake),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    stringResource(R.string.ocr_telugu_note),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                when (val s = state) {
                    OcrState.Reading -> {
                        Text(stringResource(R.string.ocr_reading))
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                            Text(stringResource(R.string.ocr_cancel))
                        }
                    }

                    is OcrState.Error -> {
                        Text(
                            stringResource(
                                when (s.error) {
                                    OcrError.UNREADABLE -> R.string.ocr_error_unreadable
                                    OcrError.TOO_LARGE -> R.string.ocr_error_too_large
                                    OcrError.TIMEOUT -> R.string.ocr_error_timeout
                                    OcrError.ENGINE -> R.string.ocr_error_engine
                                }
                            ),
                            color = MaterialTheme.colorScheme.error
                        )
                        Buttons(canReRead, onRescan = { run++ }, onRetake = onRetake, onClose = onClose, onAnalyse = null)
                    }

                    is OcrState.Done -> {
                        Text(stringResource(R.string.ocr_edit_hint), style = MaterialTheme.typography.bodyMedium)
                        if (Ocr.isWeak(text)) {
                            Text(stringResource(R.string.ocr_weak), color = MaterialTheme.colorScheme.error)
                        }
                        OutlinedTextField(
                            value = text,
                            onValueChange = { text = it },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 360.dp),
                            shape = RoundedCornerShape(16.dp)
                        )
                        Text(
                            pluralStringResource(R.plurals.ocr_char_count, text.length, text.length),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Buttons(
                            canReRead, onRescan = { run++ }, onRetake = onRetake, onClose = onClose,
                            onAnalyse = if (text.isBlank()) null else ({ onAnalyse(text) })
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Buttons(
    canReRead: Boolean, onRescan: () -> Unit, onRetake: () -> Unit, onClose: () -> Unit, onAnalyse: (() -> Unit)?
) {
    if (onAnalyse != null) {
        Button(onClick = onAnalyse, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(14.dp)) {
            Text(stringResource(R.string.ocr_analyse), fontWeight = FontWeight.SemiBold)
        }
    }
    OutlinedButton(
        onClick = if (canReRead) onRescan else onRetake,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
    ) { Text(stringResource(if (canReRead) R.string.ocr_rescan else R.string.ocr_retake)) }
    TextButton(onClick = onClose) { Text(stringResource(R.string.ocr_cancel)) }
}
