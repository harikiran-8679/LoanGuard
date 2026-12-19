package com.yukthi.loanguard.core

/**
 * What LoanGuard needs to know about one text-to-speech voice. Built from android.speech.tts.Voice in the app layer,
 * so this choice stays testable without Android.
 * [language] is the voice's language code as the engine gives it ("hi", or a three-letter code such as "hin").
 */
data class VoiceInfo(
    val name: String,
    val language: String,
    val country: String = "",
    val networkRequired: Boolean = false,
    val features: Set<String> = emptySet(),
    val quality: Int = 0,
    val latency: Int = 0
)

object VoiceChooser {
    /** Feature names used by Android's TextToSpeech.Engine (KEY_FEATURE_NETWORK_SYNTHESIS, KEY_FEATURE_NOT_INSTALLED). */
    const val FEATURE_NETWORK = "networkTts"
    const val FEATURE_NOT_INSTALLED = "notInstalled"

    private val aliases = mapOf(
        "en" to setOf("en", "eng"),
        "hi" to setOf("hi", "hin"),
        "te" to setOf("te", "tel")
    )

    fun sameLanguage(voice: VoiceInfo, appLanguage: String): Boolean {
        val want = aliases[appLanguage.lowercase()] ?: setOf(appLanguage.lowercase())
        return voice.language.lowercase() in want
    }

    /** True only for a voice that works without a network and is already on the phone. */
    fun isOffline(voice: VoiceInfo): Boolean =
        !voice.networkRequired && FEATURE_NETWORK !in voice.features && FEATURE_NOT_INSTALLED !in voice.features

    /**
     * The offline voice to use for [appLanguage] ("en", "hi" or "te"), or null when there is none.
     * A network voice is never returned, even when it is the only one. Among offline voices, an Indian one
     * (country IN) comes first, then higher quality, then lower latency, then the name, so the choice is stable.
     */
    fun choose(voices: List<VoiceInfo>, appLanguage: String): VoiceInfo? =
        voices.filter { sameLanguage(it, appLanguage) && isOffline(it) }
            .sortedWith(
                compareByDescending<VoiceInfo> { it.country.equals("IN", true) || it.country.equals("IND", true) }
                    .thenByDescending { it.quality }
                    .thenBy { it.latency }
                    .thenBy { it.name }
            )
            .firstOrNull()
}
