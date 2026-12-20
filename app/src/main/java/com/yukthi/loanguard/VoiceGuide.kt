package com.yukthi.loanguard

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import com.yukthi.loanguard.ui.theme.SecondaryButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.yukthi.loanguard.core.VoiceChooser
import com.yukthi.loanguard.core.VoiceInfo
import java.util.Locale

enum class VoiceState { LOADING, READY, NO_VOICE, NO_ENGINE }

/**
 * Reads fixed guidance aloud with the phone's text-to-speech engine, using only an installed offline voice for
 * [language]. It is given resource strings only: never message, OCR or evidence text. Nothing is logged.
 */
class Speaker(context: Context, private val language: String) {
    var state by mutableStateOf(VoiceState.LOADING)
        private set
    var speaking by mutableStateOf(false)
        private set
    /** The chosen voice's name (an engine voice id such as "hi-in-x-hia-local"), for the on-device check. */
    var voiceName: String? = null
        private set

    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var closed = false
    /** Changes on every Speak and Stop. An utterance from an older session that starts late is stopped at once. */
    @Volatile private var session = 0

    init {
        tts = try {
            TextToSpeech(context.applicationContext) { status -> main.post { onInit(status) } }
        } catch (e: Exception) {
            state = VoiceState.NO_ENGINE
            null
        }
    }

    private fun onInit(status: Int) {
        val engine = tts ?: return
        if (closed) return
        if (status != TextToSpeech.SUCCESS) {
            state = VoiceState.NO_ENGINE
            return
        }
        state = try {
            pickVoice(engine)
        } catch (e: Exception) {
            VoiceState.NO_VOICE
        }
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                if (utteranceId?.substringBefore(':') != session.toString()) {
                    try {
                        engine.stop()
                    } catch (e: Exception) {
                        // The engine may already be gone.
                    }
                }
            }
            override fun onDone(utteranceId: String?) {
                if (utteranceId == "$session:$LAST") main.post { speaking = false }
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                main.post { speaking = false }
            }
            override fun onError(utteranceId: String?, errorCode: Int) {
                main.post { speaking = false }
            }
            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                main.post { speaking = false }
            }
        })
    }

    /** Sets an installed offline voice for the language explicitly. The engine's default voice is never trusted. */
    private fun pickVoice(engine: TextToSpeech): VoiceState {
        val result = engine.setLanguage(Locale.forLanguageTag(language))
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) return VoiceState.NO_VOICE
        val voices = engine.voices.orEmpty().toList()
        val described = voices.map {
            VoiceInfo(
                it.name, it.locale.language, it.locale.country, it.isNetworkConnectionRequired,
                it.features.orEmpty(), it.quality, it.latency
            )
        }
        val chosen = VoiceChooser.choose(described, language) ?: return VoiceState.NO_VOICE
        val voice = voices.first { it.name == chosen.name }
        if (engine.setVoice(voice) != TextToSpeech.SUCCESS) return VoiceState.NO_VOICE
        voiceName = voice.name
        return VoiceState.READY
    }

    fun speak(lines: List<String>) {
        val engine = tts ?: return
        if (state != VoiceState.READY || lines.isEmpty()) return
        val current = ++session
        lines.forEachIndexed { i, line ->
            val id = "$current:" + (if (i == lines.lastIndex) LAST else "line$i")
            engine.speak(line, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, id)
        }
        speaking = true
    }

    fun stop() {
        session++
        try {
            tts?.stop()
        } catch (e: Exception) {
            // The engine may already be gone.
        }
        speaking = false
    }

    fun shutdown() {
        closed = true
        stop()
        try {
            tts?.shutdown()
        } catch (e: Exception) {
            // The engine may already be gone.
        }
        tts = null
    }

    private companion object {
        const val LAST = "last"
    }
}

/**
 * Listen / Stop for fixed guidance [lines]. It never starts by itself. Speech stops when the app goes to the
 * background, when this leaves the screen and when the language changes (the activity is recreated).
 */
@Composable
fun ListenButton(lines: List<String>) {
    val context = LocalContext.current
    val language = remember { AppLanguage.current(context) }
    val speaker = remember(language) { Speaker(context, language) }
    DisposableEffect(speaker) {
        onDispose { speaker.shutdown() }
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, speaker) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) speaker.stop()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    DisposableEffect(lines) {
        onDispose { speaker.stop() }
    }
    when (speaker.state) {
        VoiceState.LOADING -> SecondaryButton(onClick = {}, enabled = false, shape = RoundedCornerShape(14.dp)) {
            Text(stringResource(R.string.voice_listen))
        }
        VoiceState.READY -> SecondaryButton(
            onClick = {
                when {
                    speaker.speaking -> speaker.stop()
                    owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) -> speaker.speak(lines)
                }
            },
            shape = RoundedCornerShape(14.dp)
        ) { Text(stringResource(if (speaker.speaking) R.string.voice_stop else R.string.voice_listen)) }
        VoiceState.NO_VOICE, VoiceState.NO_ENGINE -> {
            var failed by remember { mutableStateOf(false) }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(if (speaker.state == VoiceState.NO_VOICE) R.string.voice_missing else R.string.voice_no_engine),
                    style = MaterialTheme.typography.bodySmall
                )
                TextButton(onClick = {
                    failed = !openFirstScreen(context, Intent("com.android.settings.TTS_SETTINGS"), Intent(Settings.ACTION_SETTINGS))
                }) { Text(stringResource(R.string.voice_settings)) }
                if (failed) Text(stringResource(R.string.voice_settings_failed), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
