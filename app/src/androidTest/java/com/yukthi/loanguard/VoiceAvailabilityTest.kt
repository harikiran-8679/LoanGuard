package com.yukthi.loanguard

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Reports, for English, Hindi and Telugu, whether the phone has an installed offline voice that LoanGuard would use.
 * It does not speak and does not change any app setting. It logs only the language, the state and the engine's
 * voice id (tag LG_VOICE).
 */
@RunWith(AndroidJUnit4::class)
class VoiceAvailabilityTest {
    @Test
    fun offlineVoicePerLanguage() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        for (language in listOf("en", "hi", "te")) {
            var speaker: Speaker? = null
            instrumentation.runOnMainSync { speaker = Speaker(context, language) }
            val deadline = System.currentTimeMillis() + 15_000
            while (speaker!!.state == VoiceState.LOADING && System.currentTimeMillis() < deadline) Thread.sleep(100)
            Log.i("LG_VOICE", "language=$language state=${speaker!!.state} voice=${speaker!!.voiceName}")
            assertNotEquals("engine did not answer for $language", VoiceState.LOADING, speaker!!.state)
            instrumentation.runOnMainSync { speaker!!.shutdown() }
        }
    }
}
