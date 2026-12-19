package com.yukthi.loanguard.core

/** The bundled snapshot and the day it was downloaded from RBI's site. */
const val DIRECTORY_FILE = "rbi_dla.csv"
const val DIRECTORY_SNAPSHOT_DATE = "18 Dec 2026"

enum class DirectoryStatus { LOADED, EMPTY, FAILED }

/** [directory] is null unless something was loaded, so a failure can never count against an app. */
class DirectoryLoad(val status: DirectoryStatus, val directory: RbiDirectory?) {
    companion object {
        fun from(read: () -> String): DirectoryLoad = try {
            val parsed = RbiDirectory.parseCsv(read())
            if (parsed.entries.isEmpty()) DirectoryLoad(DirectoryStatus.EMPTY, null)
            else DirectoryLoad(DirectoryStatus.LOADED, parsed)
        } catch (e: Exception) {
            DirectoryLoad(DirectoryStatus.FAILED, null)
        }
    }
}

data class DirectoryEntry(val appName: String, val lender: String, val packageName: String = "")

/**
 * Bundled snapshot of RBI's public directory of Digital Lending Apps.
 * RBI shows this data "as is" from lenders; a missing name is a signal, never proof.
 */
/** Up to three different lenders behind matching rows, so no single one is picked silently. */
fun lenderList(matches: List<DirectoryEntry>): String {
    val lenders = matches.map { it.lender }.distinct()
    val shown = lenders.take(3).joinToString("; ")
    return if (lenders.size > 3) "$shown; and ${lenders.size - 3} more" else shown
}

fun severalLenders(matches: List<DirectoryEntry>): Boolean = matches.map { it.lender }.distinct().size > 1

class RbiDirectory(val entries: List<DirectoryEntry>) {
    private class Indexed(val norm: String, val tokens: Set<String>, val entry: DirectoryEntry)

    private val indexed = entries.map {
        Indexed(TextNorm.normalize(it.appName).trim(), TextNorm.tokens(it.appName), it)
    }

    /** Entries whose app name equals, or is very close to, [name]. */
    fun find(name: String): List<DirectoryEntry> {
        val n = TextNorm.normalize(name).trim()
        if (n.length < 3) return emptyList()
        val t = TextNorm.tokens(name)
        return indexed.filter { it.norm == n || jaccard(t, it.tokens) >= 0.8 }.map { it.entry }
    }

    private val byPackage: Map<String, List<DirectoryEntry>> =
        entries.filter { it.packageName.isNotEmpty() }.groupBy { it.packageName.lowercase() }

    /** Exact Play Store package-id match: the strongest identity signal available offline. */
    fun findByPackage(pkg: String): List<DirectoryEntry> = byPackage[pkg.lowercase()].orEmpty()

    /**
     * Entries whose app name appears as whole words inside [text]. Names made only of everyday words
     * ("Personal Loan", "Instant Cash") are ignored, because they appear in ordinary text and prove nothing.
     */
    fun findMentioned(text: String): List<DirectoryEntry> {
        val nt = TextNorm.normalize(text)
        return indexed.filter {
            it.norm.length >= 4 && !it.tokens.all { t -> t in GENERIC } && nt.contains(" ${it.norm} ")
        }.map { it.entry }
    }

    /** Entries known by [brand] once company words are dropped: "Navi" finds "Navi Finserv Ltd". */
    fun findByBrand(brand: String): List<DirectoryEntry> {
        val wanted = TextNorm.tokens(brand)
        if (wanted.isEmpty() || wanted.any { it.length < 3 } || wanted.all { it in GENERIC }) return emptyList()
        return indexed.filter { it.tokens - COMPANY_WORDS == wanted }.map { it.entry }
    }

    private fun jaccard(a: Set<String>, b: Set<String>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val inter = a.intersect(b).size.toDouble()
        return inter / (a.size + b.size - inter)
    }

    companion object {
        private val COMPANY_WORDS = setOf(
            "finserv", "finance", "ltd", "limited", "website", "technologies", "pvt", "private", "app", "loan", "loans"
        )
        private val GENERIC = setOf(
            "loan", "loans", "personal", "instant", "cash", "credit", "money", "finance", "financial", "easy", "quick",
            "fast", "rupee", "rupees", "pay", "business", "gold", "home", "app", "digital", "lending", "lend", "emi",
            "flexi", "smart", "online", "bank", "limited", "ltd", "pvt", "private", "india", "indian", "salary",
            "advance", "now", "get", "my", "mobile", "services", "service", "capital", "wealth", "plus", "pro", "one",
            "express", "cashe", "lite", "go", "star", "prime", "direct", "pocket", "paisa"
        )

        /** Parses a CSV export. Finds the app and lender columns by header name, falling back to columns 0 and 1. */
        fun parseCsv(raw: String): RbiDirectory {
            val rows = parseRows(raw.removePrefix("\uFEFF"))
            if (rows.size < 2) return RbiDirectory(emptyList())
            val header = rows[0].map { it.trim().lowercase() }
            val lenderIdx = header.indexOfFirst {
                "lender" in it || "regulated" in it || "entity" in it || "bank" in it || "nbfc" in it
            }.takeIf { it >= 0 }
            val appIdx = header.indexOfFirst { ("app" in it || "dla" in it) && header.indexOf(it) != lenderIdx }
                .takeIf { it >= 0 } ?: 0
            val pkgIdx = header.indexOfFirst { "package" in it }.takeIf { it >= 0 }
            var lIdx = lenderIdx ?: 1
            if (lIdx == appIdx) lIdx = if (appIdx == 0) 1 else 0
            val out = ArrayList<DirectoryEntry>()
            for (r in rows.drop(1)) {
                val app = r.getOrNull(appIdx)?.trim().orEmpty()
                val lender = r.getOrNull(lIdx)?.trim().orEmpty()
                val pkg = pkgIdx?.let { r.getOrNull(it)?.trim() }.orEmpty()
                if (app.isNotEmpty()) out.add(DirectoryEntry(app, lender, pkg))
            }
            return RbiDirectory(out)
        }

        private fun parseRows(text: String): List<List<String>> {
            val rows = ArrayList<List<String>>()
            var row = ArrayList<String>()
            val sb = StringBuilder()
            var inQuotes = false
            var i = 0
            while (i < text.length) {
                val c = text[i]
                if (inQuotes) {
                    if (c == '"') {
                        if (i + 1 < text.length && text[i + 1] == '"') { sb.append('"'); i++ } else inQuotes = false
                    } else sb.append(c)
                } else if (c == '"') {
                    inQuotes = true
                } else if (c == ',') {
                    row.add(sb.toString()); sb.setLength(0)
                } else if (c == '\n' || c == '\r') {
                    if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                    row.add(sb.toString()); sb.setLength(0)
                    if (row.any { it.isNotBlank() }) rows.add(row)
                    row = ArrayList()
                } else sb.append(c)
                i++
            }
            if (sb.isNotEmpty() || row.isNotEmpty()) {
                row.add(sb.toString())
                if (row.any { it.isNotBlank() }) rows.add(row)
            }
            return rows
        }
    }
}
