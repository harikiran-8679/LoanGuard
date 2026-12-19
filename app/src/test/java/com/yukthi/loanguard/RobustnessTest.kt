package com.yukthi.loanguard

import com.yukthi.loanguard.core.AppRiskScorer
import com.yukthi.loanguard.core.InstalledApp
import com.yukthi.loanguard.core.loadWithFallback
import com.yukthi.loanguard.core.sharedMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RobustnessTest {
    @Test
    fun packageListFallsBackAndSkipsWhatCannotBeRead() {
        val read = loadWithFallback<String>(
            all = { throw RuntimeException("TransactionTooLargeException") },
            names = { listOf("a", "gone", "b") },
            one = { if (it == "gone") throw IllegalStateException("not found") else it }
        )
        assertEquals(listOf("a", "b"), read)
        assertEquals(listOf("x"), loadWithFallback(all = { listOf("x") }, names = { emptyList() }, one = { null }))
    }

    @Test
    fun sharedTextPrefersTheMessageThenTheSubject() {
        assertEquals("body", sharedMessage("body", "subject"))
        assertEquals("subject", sharedMessage("  ", "subject"))
        assertNull(sharedMessage("", null))
        assertNull(sharedMessage(null, null))
    }

    @Test
    fun calendarIsNotALendingApp() {
        assertFalse(AppRiskScorer.isLoanLike("Calendar", "com.google.android.calendar"))
        assertFalse(AppRiskScorer.isLoanLike("Blender Studio", "org.blender.app"))
        assertTrue(AppRiskScorer.isLoanLike("TestLend Instant", "com.testlend.app"))
        assertTrue(AppRiskScorer.isLoanLike("Lending Calendar", "com.x.y"))
    }

    /** An app installed with adb has no installer reported, or the shell. Day 8: information, not "sideloaded". */
    @Test
    fun adbInstallIsReportedAsInformation() {
        for ((installer, code) in listOf(null to "INSTALLER_UNKNOWN", "com.android.shell" to "INSTALLER_OTHER")) {
            val app = InstalledApp("com.yukthi.demoloan", "DemoLoan Instant Cash", installer, false, emptySet(), emptySet())
            assertTrue(AppRiskScorer.assess(app, null).result.findings.any { it.code == code && it.points == 0 })
        }
    }
}
