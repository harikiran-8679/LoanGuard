package com.yukthi.loanguard

import android.content.Context
import android.provider.Telephony
import com.yukthi.loanguard.core.WatchList

/** The user's list of apps to watch, kept on this phone. */
object WatchedApps {
    private var list: WatchList? = null

    @Synchronized
    fun get(context: Context): WatchList = list ?: run {
        val prefs = context.applicationContext.getSharedPreferences("watch", Context.MODE_PRIVATE)
        WatchList(
            read = { prefs.getStringSet(it, emptySet()).orEmpty().toSet() },
            write = { key, value -> prefs.edit().putStringSet(key, value).apply() }
        ).also { list = it }
    }

    /** Offered unchecked: the default SMS app, WhatsApp, and the demo app when present. */
    fun suggestions(context: Context): List<String?> = listOf(
        try {
            Telephony.Sms.getDefaultSmsPackage(context)
        } catch (e: Exception) {
            null
        },
        "com.whatsapp", "com.whatsapp.w4b", "com.yukthi.demoloan"
    )

    /** The app's name, or null when it is not installed. */
    fun label(context: Context, packageName: String): String? = try {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    } catch (e: Exception) {
        null
    }
}
