package com.yukthi.loanguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Day 11: every new string exists in English, Hindi and Telugu with the same placeholders, and makes no promise. */
class Day11StringsTest {
    private val keys = listOf(
        "ev_export_section", "ev_check_passed", "ev_check_failed", "ev_check_no_records", "ev_check_not_run",
        "ev_badge_empty", "ev_export_pdf_line", "ev_export_json_line", "ev_export_privacy", "ev_tech_details",
        "ev_hash_explain", "finding_no_lender_named_neutral", "finding_lender_unverifiable_neutral",
        "ocr_url_joined", "ocr_url_use_joined"
    )

    private fun load(dir: String): Map<String, String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/$dir/strings.xml"))
        val nodes = doc.getElementsByTagName("string")
        return (0 until nodes.length).associate { i ->
            val e = nodes.item(i)
            e.attributes.getNamedItem("name").nodeValue to e.textContent
        }
    }

    private fun placeholders(s: String) = Regex("%(?:\\d+\\$)?[sd]").findAll(s).map { it.value }.sorted().toList()

    @Test
    fun allKeysInAllLanguages() {
        val en = load("values")
        for (dir in listOf("values", "values-hi", "values-te")) {
            val t = load(dir)
            for (k in keys) {
                val v = t[k]
                assertTrue("$dir missing $k", !v.isNullOrBlank())
                assertEquals("$dir placeholders in $k", placeholders(en.getValue(k)), placeholders(v!!))
            }
        }
    }

    @Test
    fun wordingMakesNoPromise() {
        val banned = listOf("protected", "secure", "safe", "guarantee", "tamper-proof", "court", "certified")
        val en = load("values")
        for (k in keys) for (b in banned) assertFalse("$k says '$b'", en.getValue(k).contains(b, ignoreCase = true))
        // Success wording only in the one string shown after a check that passed.
        for (k in keys - "ev_check_passed") {
            assertFalse("$k claims a pass", Regex("passed|verified|intact", RegexOption.IGNORE_CASE).containsMatchIn(en.getValue(k)))
        }
        // The privacy warning says exactly what the code does.
        val privacy = en.getValue("ev_export_privacy")
        for (part in listOf("not encrypted", "message text", "outside the vault", "Delete all does not remove")) {
            assertTrue("privacy warning lacks '$part'", privacy.contains(part))
        }
        assertTrue(en.getValue("ev_hash_explain").contains("not a checksum of the PDF or JSON file"))
        val joined = en.getValue("ocr_url_joined")
        assertTrue(joined.startsWith("Possible correction. Check it matches the link on the screenshot."))
        assertTrue(joined.contains("Spaces removed"))
    }
}
