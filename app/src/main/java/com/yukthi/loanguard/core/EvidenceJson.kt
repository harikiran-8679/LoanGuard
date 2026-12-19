package com.yukthi.loanguard.core

/**
 * JSON export of the evidence chain, for checking it outside the app with tools/verify_evidence.py.
 * Tamper-evident, not tamper-proof. The file is NOT encrypted.
 *
 * Exactly what is hashed (unchanged from EvidenceChain, documented here so it can be checked independently):
 *   fields = [index as decimal, timestampMillis as decimal, source, text, prevHash]
 *   payload = for each field, in this order: "<length>:<field>" joined with nothing between them, where <length>
 *             is the number of UTF-16 code units of the field (Kotlin/Java String.length)
 *   hash = lowercase hex SHA-256 of the UTF-8 bytes of payload. No Unicode normalisation is applied. An unpaired
 *          surrogate is encoded by Java's UTF-8 encoder as "?" (0x3F).
 * The first record's prevHash is [EvidenceChain.GENESIS] (64 zeros). headHash is the last record's hash.
 * Stored text is written as it was stored, never translated. Non-ASCII characters are written as UTF-8; control
 * characters and unpaired surrogates are written as \uXXXX escapes, so the file is always valid UTF-8 JSON.
 */
object EvidenceJson {
    const val FORMAT = "loanguard-evidence"
    const val VERSION = 1
    const val HASHING =
        "sha256(utf8(concat(len16(f) + ':' + f for f in [index, timestampMillis, source, text, prevHash])))"

    fun headHash(records: List<EvidenceRecord>): String = records.lastOrNull()?.hash ?: EvidenceChain.GENESIS

    fun encode(records: List<EvidenceRecord>, appVersion: String, exportedAt: String): String {
        val sb = StringBuilder()
        sb.append("{\n")
        sb.append("  \"format\": ").append(str(FORMAT)).append(",\n")
        sb.append("  \"version\": ").append(VERSION).append(",\n")
        sb.append("  \"appVersion\": ").append(str(appVersion)).append(",\n")
        sb.append("  \"exportedAt\": ").append(str(exportedAt)).append(",\n")
        sb.append("  \"genesis\": ").append(str(EvidenceChain.GENESIS)).append(",\n")
        sb.append("  \"hashing\": ").append(str(HASHING)).append(",\n")
        sb.append("  \"records\": [")
        records.forEachIndexed { i, r ->
            sb.append(if (i == 0) "\n" else ",\n")
            sb.append("    {\"index\": ").append(r.index)
                .append(", \"timestampMillis\": ").append(r.timestampMillis)
                .append(", \"source\": ").append(str(r.source))
                .append(", \"text\": ").append(str(r.text))
                .append(", \"prevHash\": ").append(str(r.prevHash))
                .append(", \"hash\": ").append(str(r.hash)).append('}')
        }
        sb.append(if (records.isEmpty()) "],\n" else "\n  ],\n")
        sb.append("  \"headHash\": ").append(str(headHash(records))).append('\n')
        sb.append("}\n")
        return sb.toString()
    }

    /** A JSON string literal. */
    fun str(s: String): String {
        val sb = StringBuilder(s.length + 2).append('"')
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c == '"' -> sb.append("\\\"")
                c == '\\' -> sb.append("\\\\")
                c == '\n' -> sb.append("\\n")
                c == '\r' -> sb.append("\\r")
                c == '\t' -> sb.append("\\t")
                c < ' ' || c == '\u007f' -> sb.append(escape(c))
                Character.isHighSurrogate(c) && i + 1 < s.length && Character.isLowSurrogate(s[i + 1]) -> {
                    sb.append(c).append(s[i + 1])
                    i++
                }
                Character.isSurrogate(c) -> sb.append(escape(c))
                else -> sb.append(c)
            }
            i++
        }
        return sb.append('"').toString()
    }

    private fun escape(c: Char) = "\\u%04x".format(c.code)
}
