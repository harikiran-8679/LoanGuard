package com.yukthi.loanguard

import com.yukthi.loanguard.core.Access
import com.yukthi.loanguard.core.AppRiskScorer
import com.yukthi.loanguard.core.Finding
import com.yukthi.loanguard.core.InstalledApp
import com.yukthi.loanguard.core.RiskLevel
import com.yukthi.loanguard.core.Situation
import com.yukthi.loanguard.core.ThreatCategory
import com.yukthi.loanguard.core.safetySteps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Every code from core (findings, categories, situations, steps, levels, identity notes, permissions) must resolve
 * to a string that exists in English, Hindi and Telugu, with the same placeholders.
 */
class LocalizationTest {
    private val languages = listOf("values", "values-hi", "values-te")

    /** name -> text, for strings and for each plural item (name#quantity). */
    private fun load(dir: String): Map<String, String> {
        val file = File("src/main/res/$dir/strings.xml")
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val out = HashMap<String, String>()
        val strings = doc.getElementsByTagName("string")
        for (i in 0 until strings.length) {
            val e = strings.item(i) as Element
            out[e.getAttribute("name")] = e.textContent
        }
        val plurals = doc.getElementsByTagName("plurals")
        for (i in 0 until plurals.length) {
            val e = plurals.item(i) as Element
            val items = e.getElementsByTagName("item")
            for (j in 0 until items.length) {
                val item = items.item(j) as Element
                out[e.getAttribute("name") + "#" + item.getAttribute("quantity")] = item.textContent
            }
        }
        return out
    }

    private val tables = languages.associateWith { load(it) }

    /** Resource id -> resource name, read from the generated R class. */
    private val names: Map<Int, String> = R.string::class.java.fields.associate { it.getInt(null) to it.name }

    private fun placeholders(s: String) = Regex("%(\\d+\\$)?[sd]").findAll(s).map { it.value }.toSortedSet()

    /** Checks that the string exists in every language with the English placeholders, and that it formats. */
    private fun checkRes(id: Int?, what: String) {
        assertNotNull("No string for $what", id)
        val name = names[id] ?: error("Unknown id for $what")
        val english = tables.getValue("values")[name] ?: error("$name missing in English")
        for (lang in languages) {
            val text = tables.getValue(lang)[name]
            assertNotNull("$name ($what) missing in $lang", text)
            assertEquals("$name placeholders in $lang", placeholders(english), placeholders(text!!))
            val n = placeholders(english).size
            String.format(text.replace("%d", "%s").replace(Regex("%(\\d+)\\\$d"), "%$1\\\$s"), *Array(n) { "x" })
        }
    }

    /** All finding codes written in core, read from the source, so a new code without a string fails here. */
    private fun coreCodes(): Set<String> {
        val src = File("src/main/java/com/yukthi/loanguard/core").listFiles()!!.filter { it.extension == "kt" }
            .joinToString("\n") { it.readText() }
        // Codes passed through AppRiskScorer's match() helper are not written as Finding("..."), so add them.
        return Regex("(?:Finding|Rule)\\(\\s*\"([A-Z_]+)\"").findAll(src).map { it.groupValues[1] }.toSet() +
            setOf("IN_DIRECTORY", "NAME_MATCH_SEVERAL_LENDERS")
    }

    @Test
    fun everyFindingCodeResolvesInAllLanguages() {
        val codes = coreCodes()
        assertTrue("expected all core codes, got ${codes.size}", codes.size >= 31)
        for (code in codes) {
            val variants = when (code) {
                "DIRECTORY_NAME_MATCH" -> listOf(listOf("Mint", "ONE", "A"), listOf("Mint", "SEVERAL", "A, B"))
                "IN_DIRECTORY" -> listOf(listOf("PACKAGE_MATCH", "ONE", "A", ""), listOf("NAME_DIFFERS_OR_UNKNOWN", "ONE", "A", "UNKNOWN"))
                "OUTSIDE_STORE" -> listOf(emptyList(), listOf("com.example.installer"))
                else -> listOf(listOf("x"))
            }
            for (args in variants) checkRes(Localized.findingRes(Finding(code, 0, "", args)), "$code $args")
        }
    }

    @Test
    fun everyPermissionFindingAndExposureResolves() {
        val p = "android.permission."
        val all = setOf(
            "READ_CONTACTS", "READ_SMS", "RECEIVE_SMS", "READ_CALL_LOG", "READ_MEDIA_IMAGES", "READ_EXTERNAL_STORAGE",
            "ACCESS_FINE_LOCATION", "RECORD_AUDIO", "SYSTEM_ALERT_WINDOW", "REQUEST_INSTALL_PACKAGES"
        ).map { p + it }.toSet()
        val granted = AppRiskScorer.assess(InstalledApp("com.x.cashloan", "Cash Loan", null, false, all, all), null)
        val asked = AppRiskScorer.assess(InstalledApp("com.x.cashloan", "Cash Loan", null, false, all, emptySet()), null)
        val perms = granted.result.findings.filter { it.code.startsWith("PERM_") || it.code.startsWith("REQ_") }
        assertEquals(10, perms.size)
        for (f in perms) checkRes(Localized.findingRes(f), f.code)
        val exposures = granted.exposure + asked.exposure
        assertTrue(exposures.any { it.access == Access.ASKED_ONLY })
        for (e in exposures) checkRes(Localized.exposureRes(e), "${e.permission} ${e.access}")
    }

    @Test
    fun identityNotesCategoriesStepsAndLevelsResolve() {
        for (code in listOf("PACKAGE_MATCH", "NAME_DIFFERENT_PACKAGE", "NOT_FOUND", "SEVERAL_LENDERS", "NAME_DIFFERS_OR_UNKNOWN", "UNAVAILABLE")) {
            checkRes(Localized.identityRes(code), code)
        }
        for (c in ThreatCategory.entries) checkRes(Localized.categoryRes(c), c.name)
        for (s in Situation.entries) {
            checkRes(Localized.situationRes(s), s.name)
            for (step in safetySteps(s)) checkRes(Localized.stepRes(step.id), step.id.ifEmpty { step.text })
        }
        for (l in RiskLevel.entries) {
            checkRes(Localized.levelRes(l), l.name)
            checkRes(Localized.adviceRes(l), l.name)
        }
        for (r in listOf(AddResult.Saved, AddResult.Duplicate, AddResult.Unavailable, AddResult.Unreadable, AddResult.ChainBroken, AddResult.WriteFailed)) {
            checkRes(Localized.saveResultRes(r), r.toString())
        }
    }

    @Test
    fun keySetsMatchAcrossLanguages() {
        val english = tables.getValue("values").keys
        val translatable = english - nonTranslatable()
        for (lang in listOf("values-hi", "values-te")) {
            val keys = tables.getValue(lang).keys
            val missing = translatable.filterNot { it in keys || it.substringBefore('#') + "#other" in keys }
            assertTrue("$lang missing: $missing", missing.isEmpty())
            val extra = keys.filterNot { it in english || it.substringBefore('#') + "#other" in english }
            assertTrue("$lang has extra keys: $extra", extra.isEmpty())
        }
    }

    @Test
    fun helplinesAndKeptWordsSurviveTranslation() {
        for (lang in languages) {
            val t = tables.getValue(lang)
            assertTrue(t.getValue("step_report").contains("1930") && t.getValue("step_report").contains("cybercrime.gov.in"))
            assertTrue(t.getValue("step_tele_manas").contains("14416"))
            assertTrue(t.getValue("finding_otp_request").contains("OTP"))
            assertTrue(t.getValue("finding_kyc_phish").contains("KYC"))
            assertTrue(t.getValue("finding_apk_link").contains("APK"))
            for ((key, text) in t) {
                assertTrue("$lang $key", !text.contains("court-admissible", ignoreCase = true))
                assertTrue("$lang $key", !text.contains("tamper-proof", ignoreCase = true))
            }
        }
    }

    private fun nonTranslatable(): Set<String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/values/strings.xml"))
        val strings = doc.getElementsByTagName("string")
        return (0 until strings.length).map { strings.item(it) as Element }
            .filter { it.getAttribute("translatable") == "false" || it.getAttribute("name") == "app_name" }
            .map { it.getAttribute("name") }.toSet()
    }
}
