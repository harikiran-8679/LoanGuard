package com.yukthi.loanguard

import com.yukthi.loanguard.core.AppRiskScorer
import com.yukthi.loanguard.core.AppVerdict
import com.yukthi.loanguard.core.Identity
import com.yukthi.loanguard.core.InstallSource
import com.yukthi.loanguard.core.InstalledApp
import com.yukthi.loanguard.core.RbiDirectory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

private const val P = "android.permission."

/**
 * Day 8 C: install source per InstallSource, never "sideloaded" for an unreported installer, installer alone never
 * makes an app look dangerous. Made-up apps (fake InstalledApp values).
 */
class Day8ScanTest {
    private val real = RbiDirectory.parseCsv(File("src/main/assets/rbi_dla.csv").readText(Charsets.UTF_8))
    private val people = setOf(P + "READ_CONTACTS", P + "READ_SMS")
    private val control = setOf(P + "SYSTEM_ALERT_WINDOW", P + "REQUEST_INSTALL_PACKAGES")

    /** installer, isSystem for each of the four sources. */
    private val sources = mapOf(
        InstallSource.STORE to ("com.android.vending" to false),
        InstallSource.OTHER_INSTALLER to ("com.example.phonemaker.store" to false),
        InstallSource.UNKNOWN to (null to false),
        InstallSource.PREINSTALLED to (null to true),
    )

    private fun app(label: String, pkg: String, source: InstallSource, granted: Set<String>, requested: Set<String> = granted,
                    accessibility: Boolean = false): InstalledApp {
        val (installer, system) = sources.getValue(source)
        return InstalledApp(pkg, label, installer, system, requested, granted, accessibility)
    }

    private val ordinary = listOf(
        Triple("ShopKart", "com.example.shopkart", setOf(P + "ACCESS_FINE_LOCATION", P + "READ_MEDIA_IMAGES")),
        Triple("City Bank Mobile", "com.example.citybank", setOf(P + "READ_SMS", P + "READ_CONTACTS")),
        Triple("QuickPay UPI", "com.example.quickpay", setOf(P + "READ_CONTACTS", P + "READ_SMS")),
        Triple("ChatNow Messenger", "com.example.chatnow", setOf(P + "READ_CONTACTS", P + "RECORD_AUDIO")),
    )

    @Test
    fun installerAloneNeverMakesAnOrdinaryAppLookDangerous() {
        for ((label, pkg, perms) in ordinary) {
            for (s in InstallSource.values()) {
                val r = AppRiskScorer.assess(app(label, pkg, s, perms), real)
                assertEquals("$label / $s", AppRiskScorer.installSource(r.app), s)
                assertTrue("$label / $s: ${r.verdict} ${r.result.findings.map { it.code }}",
                    r.verdict == AppVerdict.LOW || r.verdict == AppVerdict.REVIEW_PERMISSIONS)
                assertEquals("$label / $s", 0, r.result.score)
                assertFalse("$label / $s", r.result.findings.any { it.code == "OUTSIDE_STORE" })
            }
        }
    }

    @Test
    fun flashlightWithTheRiskyMixIsReviewPermissionsFromAnySource() {
        for (s in InstallSource.values()) {
            val r = AppRiskScorer.assess(app("Bright Torch", "com.example.torch", s, people, people + control), real)
            if (s == InstallSource.PREINSTALLED) continue // preinstalled non-loan apps are not scored or listed
            assertEquals("$s", AppVerdict.REVIEW_PERMISSIONS, r.verdict)
            assertEquals("$s", 0, r.result.score)
        }
    }

    @Test
    fun unknownAndOtherInstallerAreInformationalAndNeverSideloaded() {
        val unknown = AppRiskScorer.assess(app("Rupee Fast Loan", "com.example.rupeefast", InstallSource.UNKNOWN, emptySet()), real)
        val u = unknown.result.findings.single { it.code == "INSTALLER_UNKNOWN" }
        assertEquals(0, u.points)
        assertTrue(u.explanation.contains("did not report where this app came from"))
        val other = AppRiskScorer.assess(
            app("Rupee Fast Loan", "com.example.rupeefast", InstallSource.OTHER_INSTALLER, emptySet()), real
        )
        val o = other.result.findings.single { it.code == "INSTALLER_OTHER" }
        assertEquals(0, o.points)
        assertEquals(listOf("com.example.phonemaker.store"), o.args)
        for (r in listOf(unknown, other)) {
            assertFalse(r.result.findings.any { it.code == "OUTSIDE_STORE" })
            assertFalse(r.result.findings.joinToString { it.explanation }.lowercase().contains("sideload"))
        }
        // The installer adds nothing by itself: the same loan app scores the same from a store as from elsewhere.
        val store = AppRiskScorer.assess(app("Rupee Fast Loan", "com.example.rupeefast", InstallSource.STORE, emptySet()), real)
        assertEquals(store.result.score, unknown.result.score)
        assertEquals(store.result.score, other.result.score)
        for (s in listOf(InstallSource.STORE, InstallSource.PREINSTALLED)) {
            val r = AppRiskScorer.assess(app("Rupee Fast Loan", "com.example.rupeefast", s, emptySet()), real)
            assertFalse("$s", r.result.findings.any { it.code.startsWith("INSTALLER_") })
        }
    }

    @Test
    fun comboWithLoanSignsIsModestAndNeutrallyWorded() {
        val r = AppRiskScorer.assess(app("Rupee Fast Loan", "com.example.rupeefast", InstallSource.UNKNOWN, people), real)
        val combo = r.result.findings.single { it.code == "COMBO_PATTERN" }
        assertEquals(20, combo.points)
        assertFalse(combo.explanation.lowercase().contains("sideload"))
    }

    @Test
    fun packageMatchFromAnotherInstallerIsShownButNotDiscounted() {
        val entry = real.entries.first { it.packageName.isNotEmpty() }
        val fromStore = AppRiskScorer.assess(app(entry.appName, entry.packageName, InstallSource.STORE, people), real)
        val fromOther = AppRiskScorer.assess(app(entry.appName, entry.packageName, InstallSource.OTHER_INSTALLER, people), real)
        val fromUnknown = AppRiskScorer.assess(app(entry.appName, entry.packageName, InstallSource.UNKNOWN, people), real)
        assertEquals(Identity.PACKAGE_MATCH, fromStore.identity)
        assertEquals(Identity.PACKAGE_MATCH, fromOther.identity)
        assertEquals(Identity.PACKAGE_MATCH, fromUnknown.identity)
        // Store + package match: access is shown without points. Elsewhere: access points count.
        assertTrue(fromStore.exposure.all { it.points == 0 })
        assertTrue(fromOther.exposure.any { it.points > 0 })
        assertTrue(fromUnknown.exposure.any { it.points > 0 })
    }

    @Test
    fun specialAccessWordingAsksNeverHas() {
        val langs = listOf("values", "values-hi", "values-te").associateWith {
            Regex("<string name=\"([^\"]+)\">([^<]*)</string>").findAll(File("src/main/res/$it/strings.xml").readText())
                .associate { m -> m.groupValues[1] to m.groupValues[2] }
        }
        val special = listOf("exposure_special_system_alert_window", "exposure_special_request_install_packages",
            "exposure_special_accessibility")
        val en = langs.getValue("values")
        for (k in special) {
            assertTrue(k, en.getValue(k).startsWith("Asks for the ability to"))
            assertTrue(k, en.getValue(k).contains("cannot tell"))
            assertFalse(k, Regex("(?i)\\b(has an?|is using)\\b").containsMatchIn(en.getValue(k)))
            for (l in listOf("values-hi", "values-te")) assertTrue("$l $k", langs.getValue(l).getValue(k).contains("LoanGuard"))
        }
        // Granted and requested-only stay separate wordings.
        assertTrue(en.getValue("exposure_allowed_read_contacts").startsWith("Allowed:"))
        assertTrue(en.getValue("exposure_asked_read_contacts").startsWith("Asked for, not allowed now:"))
        for ((l, m) in langs) {
            for (k in listOf("finding_installer_unknown", "finding_installer_other", "finding_combo_pattern")) {
                assertTrue("$l $k", m.containsKey(k))
                assertFalse("$l $k", m.getValue(k).lowercase().contains("sideload"))
            }
            assertFalse(l, m.containsKey("finding_outside_store"))
        }
        assertFalse(en.getValue("finding_combo_pattern").contains("sideloaded"))
    }

    @Test
    fun demoLoanResult() {
        // DemoLoan Instant Cash, installed with adb (no installer reported), with contacts and SMS allowed.
        val demo = InstalledApp("com.yukthi.demoloan", "DemoLoan Instant Cash", null, false,
            people + control + (P + "POST_NOTIFICATIONS"), people)
        val r = AppRiskScorer.assess(demo, real)
        val asked = AppRiskScorer.assess(demo.copy(granted = emptySet()), real)
        val line = "DemoLoan granted: ${r.verdict} ${r.result.score} ${r.result.findings.map { "${it.code}+${it.points}" }}\n" +
            "DemoLoan nothing granted: ${asked.verdict} ${asked.result.score} ${asked.result.findings.map { "${it.code}+${it.points}" }}"
        println(line)
        File("build/day8-demoloan.txt").writeText(line + "\n")
    }
}
