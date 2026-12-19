package com.yukthi.loanguard

import com.yukthi.loanguard.core.ProtectStep
import com.yukthi.loanguard.core.ProtectionProgress
import com.yukthi.loanguard.core.SensitiveAccess
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtectionTest {
    @Test
    fun eightStepsInFixedOrder() {
        assertEquals(
            listOf("EVIDENCE", "APP_INFO", "PERMISSIONS", "ACCESSIBILITY_OVERLAY", "UNKNOWN_APPS", "UNINSTALL", "ACCOUNTS", "REPORT"),
            ProtectStep.entries.map { it.name }
        )
        assertEquals(8, ProtectionProgress().total)
    }

    @Test
    fun progressCountsTicks() {
        var p = ProtectionProgress()
        assertEquals(0, p.done)
        p = p.toggle(ProtectStep.EVIDENCE).toggle(ProtectStep.REPORT)
        assertEquals(2, p.done)
        assertTrue(p.isDone(ProtectStep.EVIDENCE))
        assertTrue(p.isDone(ProtectStep.REPORT))
        assertFalse(p.isDone(ProtectStep.UNINSTALL))
        p = p.toggle(ProtectStep.EVIDENCE)
        assertEquals(1, p.done)
        assertFalse(p.isDone(ProtectStep.EVIDENCE))
        for (s in ProtectStep.entries) if (!p.isDone(s)) p = p.toggle(s)
        assertEquals(8, p.done)
    }

    @Test
    fun resetClearsEverything() {
        val p = ProtectionProgress().toggle(ProtectStep.ACCOUNTS).toggle(ProtectStep.UNINSTALL)
        assertEquals(0, p.reset().done)
        assertEquals("0", p.reset().save())
    }

    @Test
    fun restoreRoundTrips() {
        val p = ProtectionProgress().toggle(ProtectStep.APP_INFO).toggle(ProtectStep.UNKNOWN_APPS)
        val back = ProtectionProgress.restore(p.save())
        assertEquals(p, back)
        assertTrue(back.isDone(ProtectStep.APP_INFO))
        assertEquals(ProtectionProgress.ALL, ProtectionProgress.restore("255").bits)
    }

    @Test
    fun unknownOrCorruptStateFallsBackToZero() {
        for (bad in listOf(null, "", "  ", "abc", "-1", "256", "99999999999", "1.5", "0x0F", "\u0000")) {
            assertEquals("input <$bad>", 0, ProtectionProgress.restore(bad).done)
        }
    }

    @Test
    fun allowedAccessIsGroupedInFixedOrder() {
        val granted = setOf(
            "android.permission.READ_SMS", "android.permission.READ_CONTACTS", "android.permission.INTERNET",
            "android.permission.READ_MEDIA_IMAGES", "com.example.permission.READ_SMS"
        )
        assertEquals(
            listOf(SensitiveAccess.CONTACTS, SensitiveAccess.SMS, SensitiveAccess.PHOTOS_FILES),
            SensitiveAccess.allowed(granted)
        )
        assertEquals(emptyList<SensitiveAccess>(), SensitiveAccess.allowed(emptySet()))
        assertEquals(emptyList<SensitiveAccess>(), SensitiveAccess.allowed(setOf("com.other.permission.READ_SMS")))
    }
}
