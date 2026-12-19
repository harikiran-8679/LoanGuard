package com.yukthi.loanguard

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * No categorical identity or safety claims in user-facing text or the main docs. Package IDs and install sources
 * are identity signals; the wording must say so.
 */
class ClaimsTest {
    private val banned = listOf(
        Regex("\\bguaranteed\\b", RegexOption.IGNORE_CASE),
        Regex("\\bgenuine app", RegexOption.IGNORE_CASE),
        Regex("\\bverified app", RegexOption.IGNORE_CASE),
        Regex("\\bauthentic\\b", RegexOption.IGNORE_CASE),
        Regex("cannot be faked", RegexOption.IGNORE_CASE),
        Regex("\\bsafe app", RegexOption.IGNORE_CASE),
        Regex("असली ऐप"), Regex("सुरक्षित ऐप"), Regex("నిజమైన యాప్"), Regex("సురక్షితమైన యాప్"),
    )

    @Test
    fun noCategoricalClaims() {
        val files = listOf("values", "values-hi", "values-te").map { File("src/main/res/$it/strings.xml") } +
            listOf(File("../README.md"), File("../NOTES.md"), File("../THIRD_PARTY_NOTICES.md"))
        val hits = ArrayList<String>()
        for (f in files) {
            assertTrue("missing $f", f.exists())
            f.readLines().forEachIndexed { i, line ->
                // ("court-admissible" and "tamper-proof" in the strings are checked by LocalizationTest.)
                for (b in banned) if (b.containsMatchIn(line)) hits += "${f.name}:${i + 1}: ${b.pattern}"
            }
        }
        assertTrue("categorical claims found:\n" + hits.joinToString("\n"), hits.isEmpty())
    }
}
