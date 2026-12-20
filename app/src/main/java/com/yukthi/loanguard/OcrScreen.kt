package com.yukthi.loanguard

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import com.yukthi.loanguard.ui.theme.SecondaryButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import com.yukthi.loanguard.core.AnalyseAction
import com.yukthi.loanguard.core.OcrOption
import com.yukthi.loanguard.core.OcrPreview
import com.yukthi.loanguard.core.OcrUrlRepair
import com.yukthi.loanguard.core.OcrQualityLevel
import com.yukthi.loanguard.core.OcrQualityReason
import com.yukthi.loanguard.core.OcrSource
import com.yukthi.loanguard.core.TextOrigin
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
            SecondaryButton(
                onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                modifier = Modifier.weight(1f).heightIn(min = 52.dp)
            ) { Text(stringResource(R.string.ocr_pick)) }
            SecondaryButton(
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
    data class Ready(val preview: OcrPreview) : OcrState
    data class Error(val error: OcrError) : OcrState

    /** A camera photo is read once and deleted; another language needs a new photo. */
    data object NeedRetake : OcrState
}

/** Plain-language reason for the gate banner. */
fun ocrReasonRes(reason: OcrQualityReason): Int = when (reason) {
    OcrQualityReason.TOO_SHORT -> R.string.ocr_reason_too_short
    OcrQualityReason.MOSTLY_SYMBOLS -> R.string.ocr_reason_symbols
    OcrQualityReason.NUMBERS_AND_UI_ONLY -> R.string.ocr_reason_numbers_ui
    OcrQualityReason.GIBBERISH_LATIN -> R.string.ocr_reason_gibberish
    OcrQualityReason.UNKNOWN_SCRIPT -> R.string.ocr_reason_script
    OcrQualityReason.LOW_CONFIDENCE -> R.string.ocr_reason_low_confidence
    OcrQualityReason.NO_SENTENCES -> R.string.ocr_reason_no_sentences
}

/**
 * Reads the image, then shows the text for the user to check and edit. Nothing is analysed or saved until the user
 * taps Analyse. The text and its [OcrPreview] are held in memory only (not in saved screen state), together, so a
 * rotation discards both. [onAnalyse] gets the text and its effective OCR quality (null for typed text).
 */
@Composable
fun OcrDialog(
    session: OcrSession,
    onAnalyse: (String, OcrQualityLevel?) -> Unit,
    onClose: () -> Unit,
    onRetake: () -> Unit
) {
    val context = LocalContext.current
    var option by remember { mutableStateOf(OcrOption.AUTO) }
    var run by remember { mutableIntStateOf(0) }
    var reads by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<OcrState>(OcrState.Reading) }
    // A camera photo is deleted after its first reading, so it is read once.
    val canReRead = session.cameraFile == null
    // The photo is this app's own temporary file: delete it even if it was never read.
    DisposableEffect(session) { onDispose { session.cameraFile?.delete() } }

    // Re-scan and every language change run a fresh read and replace the whole state.
    LaunchedEffect(run, option) {
        val language = option.language
        if (language == null) {
            state = OcrState.Ready(OcrPreview.typed(option))
            return@LaunchedEffect
        }
        if (!canReRead && reads > 0) {
            state = OcrState.NeedRetake
            return@LaunchedEffect
        }
        state = OcrState.Reading
        reads++
        state = when (val out = OcrEngine.read(context, session.uri, language, session.cameraFile)) {
            is OcrOutcome.Read -> OcrState.Ready(
                OcrPreview.fromRead(out.choice.text, option, out.confidences, out.choice.source == OcrSource.DEVANAGARI)
            )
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
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((choice, label) in listOf(
                        OcrOption.AUTO to R.string.ocr_lang_auto,
                        OcrOption.ENGLISH to R.string.ocr_lang_english,
                        OcrOption.HINDI to R.string.ocr_lang_hindi,
                        OcrOption.TELUGU to R.string.ocr_lang_telugu
                    )) {
                        FilterChip(
                            selected = option == choice,
                            onClick = { option = choice },
                            label = { Text(stringResource(label)) }
                        )
                    }
                }
                if (!canReRead) {
                    Text(
                        stringResource(R.string.ocr_language_retake),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                when (val s = state) {
                    OcrState.Reading -> {
                        Text(stringResource(R.string.ocr_reading))
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        SecondaryButton(onClick = onClose, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                            Text(stringResource(R.string.ocr_cancel))
                        }
                    }

                    OcrState.NeedRetake -> {
                        Text(stringResource(R.string.ocr_need_retake))
                        Buttons(false, onRescan = {}, onRetake = onRetake, onClose = onClose)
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
                        Buttons(canReRead, onRescan = { run++ }, onRetake = onRetake, onClose = onClose)
                    }

                    is OcrState.Ready -> PreviewBody(
                        s.preview,
                        onEdit = { state = OcrState.Ready(s.preview.edit(it)) },
                        onAnalyse = {
                            val p = s.preview
                            onAnalyse(p.text, if (p.origin == TextOrigin.OCR) p.effective else null)
                        },
                        buttons = {
                            // With the Telugu choice nothing is read, so there is nothing to re-scan.
                            Buttons(
                                canReRead, onRescan = { run++ }, onRetake = onRetake, onClose = onClose,
                                showReRead = s.preview.option != OcrOption.TELUGU
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewBody(preview: OcrPreview, onEdit: (String) -> Unit, onAnalyse: () -> Unit, buttons: @Composable () -> Unit) {
    val telugu = preview.option == OcrOption.TELUGU
    // "Analyse anyway" needs one more tap; any edit asks again.
    var confirming by remember(preview.text) { mutableStateOf(false) }
    if (telugu) {
        Text(stringResource(R.string.ocr_telugu_type), style = MaterialTheme.typography.bodyMedium)
    } else {
        Text(stringResource(R.string.ocr_edit_hint), style = MaterialTheme.typography.bodyMedium)
    }
    // Typed or pasted text is not OCR text: no quality banners or reasons for it (Day 8).
    val showGate = preview.qualityRulesApply
    if (showGate && preview.effective == OcrQualityLevel.UNREADABLE) {
        Text(stringResource(R.string.ocr_gate_unreadable), color = MaterialTheme.colorScheme.error)
    } else if (showGate && preview.effective == OcrQualityLevel.DOUBTFUL) {
        Text(stringResource(R.string.ocr_gate_doubtful), color = MaterialTheme.colorScheme.error)
    }
    if (showGate && preview.effective != OcrQualityLevel.GOOD) {
        for (r in preview.reasons) FindingRow(stringResource(ocrReasonRes(r)), MaterialTheme.colorScheme.error, small = true)
    }
    if (showGate && Ocr.isWeak(preview.text)) {
        Text(stringResource(R.string.ocr_weak), color = MaterialTheme.colorScheme.error)
    }
    OutlinedTextField(
        value = preview.text,
        onValueChange = onEdit,
        modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 360.dp),
        shape = RoundedCornerShape(16.dp)
    )
    Text(
        pluralStringResource(R.plurals.ocr_char_count, preview.text.length, preview.text.length),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    // Day 10 (D): a link read with a space inside it is joined only when the user taps this; the result stays editable
    // and is what gets analysed. Nothing is opened.
    val urlFix = if (preview.origin == TextOrigin.OCR) OcrUrlRepair.suggest(preview.text) else null
    // Day 11 (C): when the whole text is one link read with several spaces, a labelled possible correction with all
    // spaces removed. Shown only; the text changes only on the tap and stays editable, and the gate still decides.
    val joinedFix = if (preview.origin == TextOrigin.OCR && urlFix == null) OcrUrlRepair.suggestJoined(preview.text) else null
    if (urlFix != null) {
        Text(stringResource(R.string.ocr_url_suggest, urlFix), style = MaterialTheme.typography.bodyMedium)
        SecondaryButton(onClick = { onEdit(urlFix) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.ocr_url_use))
        }
    } else if (joinedFix != null) {
        Text(stringResource(R.string.ocr_url_joined, joinedFix), style = MaterialTheme.typography.bodyMedium)
        SecondaryButton(onClick = { onEdit(joinedFix) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.ocr_url_use_joined))
        }
    }
    // Text typed into an emptied box counts as typed, so offer an easy way to empty it.
    if (preview.origin == TextOrigin.OCR && preview.text.isNotEmpty() && preview.effective != OcrQualityLevel.GOOD) {
        TextButton(onClick = { onEdit("") }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.ocr_clear_text)) }
    }
    when (preview.action) {
        AnalyseAction.ANALYSE -> Button(
            onClick = onAnalyse, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(14.dp)
        ) { Text(stringResource(R.string.ocr_analyse), fontWeight = FontWeight.SemiBold) }

        AnalyseAction.ANALYSE_ANYWAY -> if (!confirming) {
            SecondaryButton(
                onClick = { confirming = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
            ) { Text(stringResource(R.string.ocr_analyse_anyway)) }
        } else {
            Text(stringResource(R.string.ocr_anyway_confirm), style = MaterialTheme.typography.bodyMedium)
            SecondaryButton(
                onClick = onAnalyse, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
            ) { Text(stringResource(R.string.ocr_anyway_yes)) }
        }

        AnalyseAction.NONE -> Button(
            onClick = {}, enabled = false,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(14.dp)
        ) { Text(stringResource(R.string.ocr_analyse), fontWeight = FontWeight.SemiBold) }
    }
    buttons()
}

@Composable
private fun Buttons(
    canReRead: Boolean, onRescan: () -> Unit, onRetake: () -> Unit, onClose: () -> Unit, showReRead: Boolean = true
) {
    if (showReRead) {
        SecondaryButton(
            onClick = if (canReRead) onRescan else onRetake,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
        ) { Text(stringResource(if (canReRead) R.string.ocr_rescan else R.string.ocr_retake)) }
    }
    TextButton(onClick = onClose) { Text(stringResource(R.string.ocr_cancel)) }
}
