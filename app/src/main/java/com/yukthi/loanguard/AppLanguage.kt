package com.yukthi.loanguard

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import androidx.core.content.edit
import java.util.Locale

/**
 * The app's own language choice: English, Hindi or Telugu. Only the language tag is saved.
 * With no choice saved, the phone's language is followed when it is one of the three, otherwise English.
 */
object AppLanguage {
    private const val PREFS = "language"
    private const val KEY = "tag"
    val supported = listOf("en", "hi", "te")

    fun saved(context: Context): String? = try {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)?.takeIf { it in supported }
    } catch (e: Exception) {
        null
    }

    fun phoneDefault(): String {
        val tag = Resources.getSystem().configuration.locales[0]?.language
        return if (tag in supported) tag!! else "en"
    }

    fun current(context: Context): String = saved(context) ?: phoneDefault()

    fun set(context: Context, tag: String) {
        if (tag !in supported) return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit(commit = true) { putString(KEY, tag) }
    }

    /** A context whose resources use the chosen language. */
    fun wrap(base: Context): Context {
        val locale = Locale.forLanguageTag(current(base))
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }
}
