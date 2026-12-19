package com.yukthi.loanguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Day 9: every new guide and status string exists, non-empty, in English, Hindi and Telugu, with the same placeholders. */
class Day9StringsTest {
    private val keys = listOf(
        "ob_step", "ob_welcome_title", "ob_welcome_body", "ob_language", "ob_next", "ob_back", "ob_shield_title",
        "ob_shield_body", "ob_shield_apps", "ob_shield_private", "ob_open_settings", "ob_skip", "ob_access_off",
        "ob_access_connecting", "ob_access_not_connected", "ob_access_connected", "ob_open_app_info", "ob_start_title",
        "ob_row_link", "ob_row_scan", "ob_row_evidence", "ob_choose_apps", "ob_open_evidence", "ob_start", "ob_close",
        "setup_guide", "shield_active", "shield_no_apps", "shield_connecting", "shield_not_connected", "shield_off",
        "shield_info_off", "shield_info_connecting", "shield_info_not_connected", "shield_info_no_apps",
        "shield_info_active", "shield_try_again", "shield_choose_apps"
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
        assertEquals(38, keys.distinct().size)
    }

    @Test
    fun wordingMakesNoPromise() {
        val banned = listOf("protected", "secure", "safe", "guarantee", "every threat will", "all threats")
        val en = load("values")
        for (k in keys) for (b in banned) assertFalse("$k says '$b'", en.getValue(k).contains(b, ignoreCase = true))
        assertTrue(en.getValue("shield_info_active").contains("does not catch every threat"))
    }
}
