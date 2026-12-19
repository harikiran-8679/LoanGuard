package com.yukthi.loanguard

import com.yukthi.loanguard.core.AppRiskScorer
import com.yukthi.loanguard.core.AppVerdict
import com.yukthi.loanguard.core.InstallSource
import com.yukthi.loanguard.core.InstalledApp
import com.yukthi.loanguard.core.RbiDirectory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

private const val P = "android.permission."
private const val PLAY = "com.android.vending"
private const val SIDELOAD = "com.google.android.packageinstaller"

/** Day 7 O2: proportionate warnings for non-loan apps, install sources, payment-app look-alikes. Made-up apps. */
class Day7ScanTest {
    private val real = RbiDirectory.parseCsv(File("src/main/assets/rbi_dla.csv").readText(Charsets.UTF_8))
    private val people = setOf(P + "READ_CONTACTS", P + "READ_SMS")
    private val control = setOf(P + "SYSTEM_ALERT_WINDOW", P + "REQUEST_INSTALL_PACKAGES")

    private fun app(
        label: String, pkg: String, installer: String?, granted: Set<String> = people,
        requested: Set<String> = granted + control, accessibility: Boolean = false, system: Boolean = false
    ) = InstalledApp(pkg, label, installer, system, requested, granted, accessibility)

    @Test
    fun storeFlashlightWithRiskyMixGetsReviewPermissionsOnly() {
        val a = app("Bright Torch", "com.example.torch", PLAY, accessibility = true)
        val r = AppRiskScorer.assess(a, real)
        assertEquals(AppVerdict.REVIEW_PERMISSIONS, r.verdict)
        assertEquals(0, r.result.score)
        assertFalse(r.loanLike)
        assertEquals(listOf("PERMISSION_COMBO"), r.result.findings.map { it.code })
        val text = r.result.findings.joinToString { it.explanation }.lowercase()
        assertFalse(text.contains("loan") || text.contains("scam"))
        assertTrue(r.exposure.any { it.permission == AppRiskScorer.ACCESSIBILITY && it.points == 0 })
        assertEquals(1, AppRiskScorer.scan(listOf(a), real).size)
    }

    @Test
    fun storeAppWithoutTheMixIsNotListed() {
        val notes = app("Notes", "com.example.notes", PLAY, requested = people)
        assertTrue(AppRiskScorer.scan(listOf(notes), real).isEmpty())
        // Contacts alone plus an accessibility service is still the mix.
        val withA11y = app("Notes", "com.example.notes", PLAY, requested = people, accessibility = true)
        assertEquals(AppVerdict.REVIEW_PERMISSIONS, AppRiskScorer.assess(withA11y, real).verdict)
    }

    @Test
    fun nonLoanAppFromAnotherInstallerWithTheMixIsReviewPermissions() {
        // Day 8 (explicit update): was CAREFUL only because of the installer (+20); now REVIEW_PERMISSIONS.
        val r = AppRiskScorer.assess(app("Bright Torch", "com.example.torch", SIDELOAD, accessibility = true), real)
        assertEquals(AppVerdict.REVIEW_PERMISSIONS, r.verdict)
        assertTrue(r.result.findings.any { it.code == "PERMISSION_COMBO" })
        assertFalse(r.result.findings.any { it.code == "LOAN_LIKE" || it.code == "COMBO_PATTERN" })
    }

    @Test
    fun paymentAppsWithListedPackageAndStoreStayReviewAtMost() {
        for ((label, pkg) in listOf(
            "PhonePe" to "com.phonepe.app", "Paytm" to "net.one97.paytm",
            "Google Pay" to "com.google.android.apps.nbu.paisa.user", "BHIM" to "in.org.npci.upiapp"
        )) {
            val r = AppRiskScorer.assess(app(label, pkg, PLAY, accessibility = true), real)
            assertTrue("$label: ${r.verdict} ${r.result.findings.map { it.code }}",
                r.verdict == AppVerdict.REVIEW_PERMISSIONS || r.verdict == AppVerdict.LOW)
        }
    }

    @Test
    fun sideloadedCopyWithADirectoryNameButAnotherPackageIsFlagged() {
        val r = AppRiskScorer.assess(app("Paytm", "com.fake.paytm.loan", SIDELOAD), real)
        assertEquals(AppVerdict.HIGH, r.verdict)
        assertTrue(r.indicators.any { it.code == "NAME_COPY_DIFFERENT_PACKAGE" })
    }

    @Test
    fun installSourcesForEveryBranch() {
        assertEquals(InstallSource.STORE, AppRiskScorer.installSource(app("A", "a", PLAY)))
        assertEquals(InstallSource.STORE, AppRiskScorer.installSource(app("A", "a", "com.sec.android.app.samsungapps")))
        assertEquals(InstallSource.OTHER_INSTALLER, AppRiskScorer.installSource(app("A", "a", SIDELOAD)))
        // Not confirmed by documentation, so not treated as a store.
        assertEquals(InstallSource.OTHER_INSTALLER, AppRiskScorer.installSource(app("A", "a", "com.vivo.appstore")))
        assertEquals(InstallSource.UNKNOWN, AppRiskScorer.installSource(app("A", "a", null)))
        assertEquals(InstallSource.PREINSTALLED, AppRiskScorer.installSource(app("A", "a", null, system = true)))
        // A preinstalled non-lending app with the mix is never scored or listed.
        val sys = app("Phone", "com.android.dialer", null, accessibility = true, system = true)
        assertTrue(AppRiskScorer.scan(listOf(sys), real).isEmpty())
    }

    @Test
    fun missingDataDoesNotCrash() {
        val bare = InstalledApp("x.y", "", null, false, emptySet(), emptySet())
        AppRiskScorer.assess(bare, null)
        AppRiskScorer.assess(bare, real)
        assertTrue(AppRiskScorer.scan(listOf(bare), null).isEmpty())
    }
}
