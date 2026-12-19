package com.yukthi.loanguard

import com.yukthi.loanguard.core.AppRiskScorer
import com.yukthi.loanguard.core.DirectoryEntry
import com.yukthi.loanguard.core.InstalledApp
import com.yukthi.loanguard.core.LinkAnalyzer
import com.yukthi.loanguard.core.RbiDirectory
import com.yukthi.loanguard.core.Situation
import com.yukthi.loanguard.core.StepLink
import com.yukthi.loanguard.core.VERIFIED_CONTACTS
import com.yukthi.loanguard.core.WatchList
import com.yukthi.loanguard.core.lenderList
import com.yukthi.loanguard.core.safetySteps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchListTest {
    private val saved = HashMap<String, Set<String>>()
    private val list = WatchList({ saved[it].orEmpty() }, { k, v -> saved[k] = v })

    @Test
    fun nothingIsWatchedUntilTheUserChooses() {
        list.noteSeen("com.whatsapp")
        assertTrue(list.watched.isEmpty())
        assertFalse(list.isWatched("com.whatsapp"))
        list.set("com.whatsapp", true)
        assertTrue(list.isWatched("com.whatsapp"))
        list.set("com.whatsapp", false)
        assertFalse(list.isWatched("com.whatsapp"))
    }

    @Test
    fun choicesLeaveOutUninstalledAppsAndDoNotGuessAMissingSmsApp() {
        list.set("gone.app", true)
        list.noteSeen("b.app")
        list.noteSeen("a.app")
        val choices = list.choices(listOf(null, "a.app", "com.whatsapp")) { it != "gone.app" }
        assertEquals(listOf("a.app", "com.whatsapp", "b.app"), choices)
    }

    @Test
    fun aVeryLongListIsHandled() {
        repeat(500) { list.noteSeen("app.$it") }
        assertEquals(500, list.choices(emptyList()) { true }.size)
    }
}

class IdentityTest {
    private val directory = RbiDirectory(
        listOf(
            DirectoryEntry("ZapCredit", "Lender A", "com.zap.a"),
            DirectoryEntry("MintMoney", "Lender A"), DirectoryEntry("MintMoney", "Lender B"),
            DirectoryEntry("MintMoney", "Lender C"), DirectoryEntry("MintMoney", "Lender D"),
            DirectoryEntry("OwlLoan", "Lender E")
        )
    )

    private fun findings(label: String, pkg: String) = AppRiskScorer.assess(
        InstalledApp(pkg, label, "com.android.vending", false, emptySet(), emptySet()), directory
    ).result.findings

    private fun text(label: String, pkg: String, code: String) = findings(label, pkg).single { it.code == code }.explanation

    @Test
    fun eachKindOfMatchSaysWhatItIs() {
        assertTrue(text("ZapCredit", "com.zap.a", "IN_DIRECTORY").startsWith("Package ID matches"))
        assertTrue(text("ZapCredit", "com.other", "NAME_COPY_DIFFERENT_PACKAGE").contains("package ID differs"))
        assertTrue(text("OwlLoan", "com.owl", "IN_DIRECTORY").contains("package unknown"))
        val several = text("MintMoney", "com.mint.cash", "NAME_MATCH_SEVERAL_LENDERS")
        assertTrue(several, several.contains("Lender A; Lender B; Lender C; and 1 more"))
        assertTrue(findings("Fast Cash", "com.x").any { it.code == "NOT_IN_DIRECTORY" })
    }

    @Test
    fun aMessageNamingASharedNameListsTheLenders() {
        val f = LinkAnalyzer.analyze("Get a loan on MintMoney app", directory).findings.single { it.code == "DIRECTORY_NAME_MATCH" }
        assertTrue(f.explanation, f.explanation.contains("several lenders") && f.explanation.contains("Lender B"))
        assertEquals(0, f.points)
        assertEquals("Lender A", lenderList(listOf(DirectoryEntry("x", "Lender A"), DirectoryEntry("y", "Lender A"))))
    }
}

class SafetyStepsTest {
    @Test
    fun eachSituationHasTwoToFourSteps() {
        for (s in Situation.entries) assertTrue(s.name, safetySteps(s).size in 2..4)
        assertTrue(safetySteps(emptySet()).isEmpty())
    }

    @Test
    fun stepsAreNotRepeatedAndKeepTheirLinks() {
        val all = safetySteps(Situation.entries.toSet())
        assertEquals(all.size, all.distinct().size)
        assertTrue(all.any { it.link == StepLink.EVIDENCE } && all.any { it.link == StepLink.APP_SETTINGS })
    }

    @Test
    fun onlyVerifiedContactsAreShown() {
        val text = Situation.entries.flatMap { safetySteps(it) }.joinToString(" ") { it.text }
        val numbers = Regex("\\d{3,}").findAll(text).map { it.value }.toList()
        val sites = Regex("[a-z]+(\\.[a-z]+)+").findAll(text).map { it.value }.toList()
        assertTrue((numbers + sites).isNotEmpty())
        assertEquals(emptyList<String>(), (numbers + sites).filter { it !in VERIFIED_CONTACTS })
        assertTrue(safetySteps(Situation.THREATENED).any { "14416" in it.text })
    }
}
