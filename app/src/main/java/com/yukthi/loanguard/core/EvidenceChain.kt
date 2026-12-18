package com.yukthi.loanguard.core

import java.security.MessageDigest

data class EvidenceRecord(
    val index: Int,
    val timestampMillis: Long,
    val source: String,
    val text: String,
    val prevHash: String,
    val hash: String
)

/**
 * Hash-chained evidence log. Each record's hash covers its content and the previous hash, so editing,
 * deleting or reordering an earlier record is detected by [verify]. This is tamper-EVIDENT, not tamper-proof:
 * someone who rewrites the whole chain could recompute every hash, so the app should also keep the latest
 * head hash somewhere separate (planned: Keystore-signed head).
 */
object EvidenceChain {
    val GENESIS: String = "0".repeat(64)

    fun append(chain: List<EvidenceRecord>, timestampMillis: Long, source: String, text: String): List<EvidenceRecord> {
        val prev = chain.lastOrNull()?.hash ?: GENESIS
        val idx = chain.size
        return chain + EvidenceRecord(idx, timestampMillis, source, text, prev,
            hashOf(idx, timestampMillis, source, text, prev))
    }

    fun verify(chain: List<EvidenceRecord>): Boolean {
        for ((i, r) in chain.withIndex()) {
            val expectedPrev = if (i == 0) GENESIS else chain[i - 1].hash
            if (r.index != i || r.prevHash != expectedPrev) return false
            if (r.hash != hashOf(r.index, r.timestampMillis, r.source, r.text, r.prevHash)) return false
        }
        return true
    }

    /** True if the newest record already holds the same source and text (notifications are often re-posted). */
    fun isDuplicateOfLast(chain: List<EvidenceRecord>, source: String, text: String): Boolean =
        chain.lastOrNull()?.let { it.source == source && it.text == text } == true

    /** True if this exact message (source, text and time) is already anywhere in the chain. */
    fun containsMessage(chain: List<EvidenceRecord>, source: String, text: String, timestampMillis: Long): Boolean =
        chain.any { it.timestampMillis == timestampMillis && it.source == source && it.text == text }

    private fun hashOf(index: Int, ts: Long, source: String, text: String, prev: String): String {
        val fields = listOf(index.toString(), ts.toString(), source, text, prev)
        val payload = fields.joinToString("") { "${it.length}:$it" }
        val bytes = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
