package com.yukthi.loanguard

import com.yukthi.loanguard.core.ShieldState
import com.yukthi.loanguard.core.ShieldStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** Day 9: every input combination of the Threat Shield status. */
class ShieldStatusTest {
    private fun expected(granted: Boolean, connected: Boolean, apps: Int, waited: Boolean): ShieldState = when {
        !granted -> ShieldState.OFF
        !connected && waited -> ShieldState.NOT_CONNECTED
        !connected -> ShieldState.CONNECTING
        apps == 0 -> ShieldState.NO_APPS
        else -> ShieldState.ACTIVE
    }

    @Test
    fun wholeTable() {
        var cases = 0
        for (granted in listOf(false, true)) for (connected in listOf(false, true))
            for (apps in listOf(0, 1, 3)) for (waited in listOf(false, true)) {
                assertEquals(
                    "granted=$granted connected=$connected apps=$apps waited=$waited",
                    expected(granted, connected, apps, waited),
                    ShieldStatus.of(granted, connected, apps, waited)
                )
                cases++
            }
        assertEquals(24, cases)
    }

    @Test
    fun accessAloneIsNeverActive() {
        for (connected in listOf(false, true)) for (waited in listOf(false, true))
            assertNotEquals(ShieldState.ACTIVE, ShieldStatus.of(true, connected, 0, waited))
        assertEquals(ShieldState.NO_APPS, ShieldStatus.of(true, true, 0, false))
        assertEquals(ShieldState.NO_APPS, ShieldStatus.of(true, true, 0, true))
    }

    @Test
    fun connectedButNotGrantedIsOff() {
        for (apps in listOf(0, 2)) for (waited in listOf(false, true))
            assertEquals(ShieldState.OFF, ShieldStatus.of(false, true, apps, waited))
    }

    @Test
    fun graceOnlyAffectsNotConnected() {
        assertEquals(ShieldState.CONNECTING, ShieldStatus.of(true, false, 2, false))
        assertEquals(ShieldState.NOT_CONNECTED, ShieldStatus.of(true, false, 2, true))
        assertEquals(ShieldState.ACTIVE, ShieldStatus.of(true, true, 2, true))
        assertEquals(ShieldState.OFF, ShieldStatus.of(false, false, 2, true))
        assertEquals(ShieldState.NO_APPS, ShieldStatus.of(true, true, -1, false))
        assertEquals(8_000L, ShieldStatus.GRACE_MILLIS)
    }
}
