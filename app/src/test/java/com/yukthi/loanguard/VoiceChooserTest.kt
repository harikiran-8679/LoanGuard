package com.yukthi.loanguard

import com.yukthi.loanguard.core.VoiceChooser
import com.yukthi.loanguard.core.VoiceInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Only installed, offline voices in the app's language may be chosen. Voice names here are made up. */
class VoiceChooserTest {
    private val net = VoiceInfo("hi-in-x-net", "hin", "IND", networkRequired = true, quality = 500)
    private val netFeature = VoiceInfo("hi-in-x-netfeat", "hi", "IN", features = setOf(VoiceChooser.FEATURE_NETWORK), quality = 500)
    private val local = VoiceInfo("hi-in-x-local", "hin", "IND", quality = 300)

    @Test
    fun offlineVoiceIsPreferredOverABetterNetworkVoice() {
        assertEquals(local, VoiceChooser.choose(listOf(net, netFeature, local), "hi"))
    }

    @Test
    fun networkOnlyVoicesAreRejected() {
        assertNull(VoiceChooser.choose(listOf(net, netFeature), "hi"))
    }

    @Test
    fun voiceNotYetDownloadedIsRejected() {
        val pending = VoiceInfo("te-in-x-pending", "tel", "IND", features = setOf(VoiceChooser.FEATURE_NOT_INSTALLED))
        assertNull(VoiceChooser.choose(listOf(pending), "te"))
    }

    @Test
    fun emptyListGivesNoVoice() {
        assertNull(VoiceChooser.choose(emptyList(), "en"))
    }

    @Test
    fun otherLanguagesAreNeverUsed() {
        val english = VoiceInfo("en-in-x-local", "en", "IN", quality = 400)
        assertNull(VoiceChooser.choose(listOf(english, local), "te"))
        assertEquals(english, VoiceChooser.choose(listOf(english, local), "en"))
    }

    @Test
    fun indianVoiceComesFirstThenQuality() {
        val us = VoiceInfo("en-us-x-local", "eng", "USA", quality = 500)
        val inLow = VoiceInfo("en-in-x-a", "eng", "IND", quality = 300)
        val inHigh = VoiceInfo("en-in-x-b", "eng", "IND", quality = 400)
        assertEquals(inHigh, VoiceChooser.choose(listOf(us, inLow, inHigh), "en"))
        assertEquals(us, VoiceChooser.choose(listOf(us), "en"))
    }

    @Test
    fun threeLetterAndTwoLetterCodesBothMatch() {
        assertEquals(local, VoiceChooser.choose(listOf(local), "hi"))
        val te = VoiceInfo("te", "te", "IN")
        assertEquals(te, VoiceChooser.choose(listOf(te), "te"))
    }
}
