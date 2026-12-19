package com.yukthi.loanguard

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Every Protection Mode screen, opened for an app that is not installed, and a screen that does not exist.
 * Run on an emulator: it opens Settings screens. It never changes a setting.
 */
@RunWith(AndroidJUnit4::class)
class ProtectionIntentsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val missing = "com.example.notinstalled.app"

    @Test
    fun everyScreenOpensWithoutCrashForAMissingApp() {
        val lists = listOf(
            ProtectionIntents.appInfo(missing),
            ProtectionIntents.accessibility(),
            ProtectionIntents.overlay(missing),
            ProtectionIntents.overlay(null),
            ProtectionIntents.unknownApps(missing),
            ProtectionIntents.unknownApps(null)
        )
        for (intents in lists) {
            assertNotEquals(intents.first().action, Opened.NONE, ProtectionIntents.open(context, intents))
        }
    }

    @Test
    fun aScreenThatDoesNotExistFallsBackToSettings() {
        val result = ProtectionIntents.open(context, listOf(Intent("com.example.NO_SUCH_SETTINGS_SCREEN")))
        assertEquals(Opened.FALLBACK, result)
    }
}
