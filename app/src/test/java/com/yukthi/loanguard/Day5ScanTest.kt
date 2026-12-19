package com.yukthi.loanguard

import com.yukthi.loanguard.core.Access
import com.yukthi.loanguard.core.AppRiskScorer
import com.yukthi.loanguard.core.AppVerdict
import com.yukthi.loanguard.core.Identity
import com.yukthi.loanguard.core.InstalledApp
import com.yukthi.loanguard.core.RbiDirectory
import com.yukthi.loanguard.core.RiskLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

private const val P = "android.permission."
private const val PLAY = "com.android.vending"
private const val SIDELOAD = "com.google.android.packageinstaller"
private val PEOPLE = setOf(P + "READ_CONTACTS", P + "READ_SMS")

/** Access, warning signs and directory identity are kept apart. All apps here are made up. */
class Day5ScanTest {
    private val directory = RbiDirectory.parseCsv(
        "lender,app,package\n" +
            "Alpha Finance,PayBird,com.paybird.app\n" +
            "Alpha Finance,OwlMoney,\n" +
            "Alpha Finance,Mint,\n" +
            "Beta Finance,Mint,\n"
    )

    private fun assess(
        label: String, pkg: String, installer: String?, granted: Set<String> = PEOPLE,
        requested: Set<String> = granted, rbi: RbiDirectory? = directory
    ) = AppRiskScorer.assess(InstalledApp(pkg, label, installer, false, requested, granted), rbi)

    private fun codes(label: String, pkg: String, installer: String?) =
        assess(label, pkg, installer).result.findings.map { it.code }

    @Test
    fun storeInstalledPackageMatchAsksForReviewOnly() {
        val r = assess(
            "PayBird", "com.paybird.app", PLAY,
            requested = PEOPLE + (P + "SYSTEM_ALERT_WINDOW") + (P + "REQUEST_INSTALL_PACKAGES")
        )
        assertEquals(AppVerdict.REVIEW_PERMISSIONS, r.verdict)
        assertEquals(RiskLevel.LOW, r.result.level)
        assertEquals(0, r.result.score)
        assertEquals(Identity.PACKAGE_MATCH, r.identity)
        assertEquals(4, r.exposure.size)
        assertTrue(r.exposure.all { it.points == 0 })
        assertTrue(r.identityNote!!.contains("does not mean the app is safe"))
        assertTrue(AppRiskScorer.scan(listOf(r.app), directory).size == 1)
    }

    // Day 8 (explicit update): OUTSIDE_STORE (+20) is gone; the installer is information (INSTALLER_OTHER or
    // INSTALLER_UNKNOWN, 0 points). The package match is shown, and access is still scored (no discount).
    @Test
    fun samePackageFromAnUnknownInstallerIsShownButNotDiscounted() {
        val store = assess("PayBird", "com.paybird.app", PLAY)
        for ((installer, code) in listOf(SIDELOAD to "INSTALLER_OTHER", null to "INSTALLER_UNKNOWN")) {
            val r = assess("PayBird", "com.paybird.app", installer)
            assertEquals(Identity.PACKAGE_MATCH, r.identity)
            assertTrue(r.indicators.any { it.code == code && it.points == 0 })
            assertTrue(r.exposure.all { it.points > 0 })
            assertTrue(r.result.score > store.result.score)
            assertTrue(r.verdict == AppVerdict.HIGH || r.verdict == AppVerdict.CAREFUL)
        }
    }

    @Test
    fun sameNameWithADifferentPackageIsFlagged() {
        val store = assess("PayBird", "com.other.paybird", PLAY)
        assertTrue(store.indicators.any { it.code == "NAME_COPY_DIFFERENT_PACKAGE" })
        assertEquals(Identity.NAME_MATCH, store.identity)
        assertEquals(AppVerdict.CAREFUL, store.verdict)
        assertEquals(AppVerdict.HIGH, assess("PayBird", "com.other.paybird", SIDELOAD).verdict)
    }

    @Test
    fun nameOnlyMatchGetsNoDiscount() {
        val unknown = assess("OwlMoney", "com.owl", PLAY)
        assertEquals(Identity.PACKAGE_UNKNOWN, unknown.identity)
        assertEquals(40, unknown.result.score)
        assertEquals(AppVerdict.CAREFUL, unknown.verdict)
        val several = assess("Mint", "com.mint.cash", PLAY)
        assertEquals(Identity.SEVERAL_LENDERS, several.identity)
        assertEquals(40, several.result.score)
    }

    @Test
    fun unknownLoanAppWithContactsAndSmsIsFlaggedAsBefore() {
        val side = assess("Fast Cash Loan", "com.fast.cash", SIDELOAD)
        // Day 8 (explicit update): OUTSIDE_STORE replaced by INSTALLER_OTHER (0 points).
        assertEquals(
            setOf("INSTALLER_OTHER", "LOAN_LIKE", "PERM_READ_CONTACTS", "PERM_READ_SMS", "COMBO_PATTERN", "NOT_IN_DIRECTORY"),
            side.result.findings.map { it.code }.toSet()
        )
        // Day 8 (explicit update): 85 (was 100 = 105 capped, with OUTSIDE_STORE +20); still HIGH.
        assertEquals(85, side.result.score)
        assertEquals(AppVerdict.HIGH, side.verdict)
        val store = assess("Fast Cash Loan", "com.fast.cash", PLAY)
        assertEquals(65, store.result.score)
        assertEquals(Identity.NOT_FOUND, store.identity)
    }

    @Test
    fun demoLoanStaysHighWithTheBundledDirectory() {
        val real = RbiDirectory.parseCsv(File("src/main/assets/rbi_dla.csv").readText(Charsets.UTF_8))
        val all = PEOPLE + (P + "SYSTEM_ALERT_WINDOW") + (P + "REQUEST_INSTALL_PACKAGES")
        val r = assess("DemoLoan Instant Cash", "com.yukthi.demoloan", null, requested = all, rbi = real)
        assertEquals(AppVerdict.HIGH, r.verdict)
        assertEquals(100, r.result.score)
    }

    @Test
    fun allowedAndAskedOnlyAreKeptApart() {
        val r = assess(
            "Fast Cash Loan", "com.fast.cash", PLAY, granted = setOf(P + "READ_SMS"),
            requested = PEOPLE + (P + "SYSTEM_ALERT_WINDOW")
        )
        val access = r.exposure.associate { it.permission.substringAfterLast('.') to it.access }
        assertEquals(Access.ALLOWED, access["READ_SMS"])
        assertEquals(Access.ASKED_ONLY, access["READ_CONTACTS"])
        assertEquals(Access.SPECIAL, access["SYSTEM_ALERT_WINDOW"])
        assertEquals(0, r.exposure.single { it.access == Access.ASKED_ONLY }.points)
    }

    @Test
    fun accessAloneAddsNoPointsToAnAppThatIsNotAboutLoans() {
        // Day 8 (explicit update): the installer alone no longer makes it "Be careful".
        val r = assess("Notes", "com.some.notes", null)
        assertEquals(listOf("INSTALLER_UNKNOWN"), r.result.findings.map { it.code })
        assertEquals(0, r.result.score)
        assertEquals(AppVerdict.REVIEW_PERMISSIONS, r.verdict)
        assertEquals(2, r.exposure.size)
        assertEquals(null, r.identity)
        assertTrue(AppRiskScorer.scan(listOf(assess("Notes", "com.some.notes", PLAY).app), directory).isEmpty())
    }

    @Test
    fun missingDirectoryIsSaidAndGivesNoDiscount() {
        val r = assess("Fast Cash Loan", "com.fast.cash", PLAY, rbi = null)
        assertEquals(Identity.UNAVAILABLE, r.identity)
        assertEquals(40, r.result.score)
        assertFalse("NOT_IN_DIRECTORY" in codes("PayBird", "com.paybird.app", PLAY))
    }

    @Test
    fun preinstalledLendingAppShowsAccessAndIdentityWithoutPoints() {
        val app = InstalledApp("com.paybird.app", "PayBird", null, true, PEOPLE, PEOPLE)
        val r = AppRiskScorer.assess(app, directory)
        assertEquals(0, r.result.score)
        assertEquals(2, r.exposure.size)
        assertEquals(Identity.PACKAGE_MATCH, r.identity)
        assertEquals(AppVerdict.REVIEW_PERMISSIONS, r.verdict)
        val dialer = InstalledApp("com.android.dialer", "Phone", null, true, PEOPLE, PEOPLE)
        assertTrue(AppRiskScorer.scan(listOf(dialer), directory).isEmpty())
    }
}
