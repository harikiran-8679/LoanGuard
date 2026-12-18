package com.yukthi.loanguard.core

import java.util.Base64

/**
 * Plain-text format for the evidence chain, one record per line:
 * index|timestamp|base64(source)|base64(text)|prevHash|hash
 * Base64 keeps '|' and newlines inside messages from breaking the format. The Android layer encrypts the whole string.
 */
object EvidenceCodec {
    private const val VERSION = "LG1"

    fun encode(chain: List<EvidenceRecord>): String {
        val enc = Base64.getEncoder()
        val sb = StringBuilder(VERSION).append('\n')
        for (r in chain) {
            sb.append(r.index).append('|')
                .append(r.timestampMillis).append('|')
                .append(enc.encodeToString(r.source.toByteArray(Charsets.UTF_8))).append('|')
                .append(enc.encodeToString(r.text.toByteArray(Charsets.UTF_8))).append('|')
                .append(r.prevHash).append('|')
                .append(r.hash).append('\n')
        }
        return sb.toString()
    }

    /** Returns null if the data is not a valid LoanGuard evidence file. Hash validity is checked separately by EvidenceChain.verify. */
    fun decode(data: String): List<EvidenceRecord>? {
        try {
            val lines = data.split('\n').filter { it.isNotEmpty() }
            if (lines.isEmpty() || lines[0] != VERSION) return null
            val dec = Base64.getDecoder()
            val out = ArrayList<EvidenceRecord>()
            for (line in lines.drop(1)) {
                val p = line.split('|')
                if (p.size != 6) return null
                out.add(
                    EvidenceRecord(
                        index = p[0].toInt(),
                        timestampMillis = p[1].toLong(),
                        source = String(dec.decode(p[2]), Charsets.UTF_8),
                        text = String(dec.decode(p[3]), Charsets.UTF_8),
                        prevHash = p[4],
                        hash = p[5]
                    )
                )
            }
            return out
        } catch (e: Exception) {
            return null
        }
    }
}
