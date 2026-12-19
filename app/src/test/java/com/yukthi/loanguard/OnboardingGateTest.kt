package com.yukthi.loanguard

import com.yukthi.loanguard.core.ExistingUserSignals
import com.yukthi.loanguard.core.OnboardingDecision
import com.yukthi.loanguard.core.OnboardingFlags
import com.yukthi.loanguard.core.OnboardingFlow
import com.yukthi.loanguard.core.OnboardingGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Day 9: the first-run guide decision and the in-progress flag. */
class OnboardingGateTest {
    private class MemoryFlags(override var done: Boolean = false, override var inProgress: Boolean = false) : OnboardingFlags

    private fun signals(bits: Int) = ExistingUserSignals(
        updatedInPlace = bits and 1 != 0,
        languageSaved = bits and 2 != 0,
        watchedAppsChosen = bits and 4 != 0,
        evidenceDataExists = bits and 8 != 0,
        notificationAccessGranted = bits and 16 != 0,
        protectionTicksExist = bits and 32 != 0
    )

    @Test
    fun wholeDecisionTable() {
        var cases = 0
        for (done in listOf(false, true)) for (inProgress in listOf(false, true)) for (bits in 0 until 64) {
            val expected = when {
                done -> OnboardingDecision.SKIP
                inProgress -> OnboardingDecision.SHOW
                bits != 0 -> OnboardingDecision.SKIP_AND_MARK_DONE
                else -> OnboardingDecision.SHOW
            }
            assertEquals("done=$done inProgress=$inProgress bits=$bits", expected, OnboardingGate.decide(done, inProgress, signals(bits)))
            cases++
        }
        assertEquals(256, cases)
    }

    @Test
    fun eachExistingUserSignalAloneSkips() {
        for (bit in 0 until 6) {
            assertEquals(OnboardingDecision.SKIP_AND_MARK_DONE, OnboardingGate.decide(false, false, signals(1 shl bit)))
        }
        assertEquals(OnboardingDecision.SHOW, OnboardingGate.decide(false, false, ExistingUserSignals()))
    }

    @Test
    fun freshInstallShowsAndMarksInProgress() {
        val flags = MemoryFlags()
        assertTrue(OnboardingFlow(flags).start(ExistingUserSignals()))
        assertTrue(flags.inProgress)
        assertFalse(flags.done)
    }

    @Test
    fun interruptedAfterLanguageChoiceStillShows() {
        val flags = MemoryFlags()
        val flow = OnboardingFlow(flags)
        assertTrue(flow.start(ExistingUserSignals()))
        flow.beforeSetupChange(firstRun = true) // then the language is saved
        // The app is closed before "Start using LoanGuard". Next launch: the saved language is now a signal.
        assertTrue(OnboardingFlow(flags).start(ExistingUserSignals(languageSaved = true)))
        assertFalse(flags.done)
    }

    @Test
    fun interruptedAfterNotificationAccessStillShows() {
        val flags = MemoryFlags()
        val flow = OnboardingFlow(flags)
        assertTrue(flow.start(ExistingUserSignals()))
        flow.beforeSetupChange(firstRun = true) // then Settings opens and access is turned on
        assertTrue(OnboardingFlow(flags).start(ExistingUserSignals(notificationAccessGranted = true)))
        assertTrue(OnboardingFlow(flags).start(ExistingUserSignals(languageSaved = true, notificationAccessGranted = true)))
        assertFalse(flags.done)
    }

    @Test
    fun interruptedThenUpdatedInPlaceStillShows() {
        val flags = MemoryFlags(inProgress = true)
        assertTrue(OnboardingFlow(flags).start(ExistingUserSignals(updatedInPlace = true, languageSaved = true)))
    }

    @Test
    fun finishingEndsItForGood() {
        val flags = MemoryFlags()
        val flow = OnboardingFlow(flags)
        flow.start(ExistingUserSignals())
        flow.finish()
        assertTrue(flags.done)
        assertFalse(flags.inProgress)
        // Fresh install later updated in place: still no guide.
        assertFalse(OnboardingFlow(flags).start(ExistingUserSignals(updatedInPlace = true)))
        assertFalse(OnboardingFlow(flags).start(ExistingUserSignals()))
    }

    @Test
    fun existingUserIsMarkedDoneAndNeverShown() {
        val flags = MemoryFlags()
        assertFalse(OnboardingFlow(flags).start(ExistingUserSignals(updatedInPlace = true, evidenceDataExists = true)))
        assertTrue(flags.done)
        assertFalse(flags.inProgress)
    }

    @Test
    fun reopeningTheGuideNeverMakesAnExistingUserNew() {
        val flags = MemoryFlags()
        val flow = OnboardingFlow(flags)
        flow.start(ExistingUserSignals(languageSaved = true)) // existing user, marked done
        // "Setup guide" from the menu: the guide is not first-run, so a language change there sets nothing.
        flow.beforeSetupChange(firstRun = false)
        assertTrue(flags.done)
        assertFalse(flags.inProgress)
        // Even a stray first-run call cannot reopen setup for a user who is done.
        flow.beforeSetupChange(firstRun = true)
        assertFalse(flags.inProgress)
        assertFalse(OnboardingFlow(flags).start(ExistingUserSignals()))
    }
}
