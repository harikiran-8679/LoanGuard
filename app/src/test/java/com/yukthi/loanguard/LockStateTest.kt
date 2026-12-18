package com.yukthi.loanguard

import com.yukthi.loanguard.core.LockState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockStateTest {
    private val locked = LockState(hasAuthenticator = true)

    @Test
    fun startsLockedAndOpensAfterAuthentication() {
        assertFalse(locked.contentVisible)
        assertTrue(locked.authenticated().contentVisible)
    }

    @Test
    fun locksAgainOnStopOrTabChange() {
        assertFalse(locked.authenticated().left().contentVisible)
    }

    @Test
    fun noScreenLockNeverLocksTheOwnerOut() {
        assertTrue(LockState(hasAuthenticator = false).contentVisible)
        assertTrue(LockState(hasAuthenticator = false).left().contentVisible)
    }

    @Test
    fun addingAScreenLockLocksAndRemovingItOpens() {
        val open = LockState(hasAuthenticator = false)
        assertFalse(open.availability(true).contentVisible)
        assertTrue(locked.availability(false).contentVisible)
        // Nothing changes when availability is unchanged, so a resume does not drop an unlock.
        assertTrue(locked.authenticated().availability(true).contentVisible)
    }

    @Test
    fun toggleCannotBeTurnedOffWhileLocked() {
        assertTrue(locked.requireUnlock(false).requireUnlock)
        assertFalse(locked.requireUnlock(false).contentVisible)
    }

    @Test
    fun toggleOffOpensDirectlyEvenAfterLeaving() {
        val off = locked.authenticated().requireUnlock(false)
        assertTrue(off.left().contentVisible)
        val on = off.left().requireUnlock(true)
        assertTrue(on.contentVisible)
        assertFalse(on.left().contentVisible)
    }
}
