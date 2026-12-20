package com.yukthi.loanguard.core

/** Day 11 (B): what the Evidence screen may say about the hash chain of the records it shows. */
enum class ChainCheck {
    /** The file could not be read, so nothing was checked. */
    NOT_RUN,

    /** There are no records to check. */
    NO_RECORDS,

    /** [EvidenceChain.verify] ran on exactly these records and returned true. */
    PASSED,

    /** [EvidenceChain.verify] ran on exactly these records and returned false. */
    FAILED;

    companion object {
        /**
         * Runs [EvidenceChain.verify] on [records] (read-only). The screen calls this again for every new record list,
         * so a result is never carried over to a different set of records. Success is never a default.
         */
        fun of(records: List<EvidenceRecord>, readable: Boolean): ChainCheck = when {
            !readable -> NOT_RUN
            records.isEmpty() -> NO_RECORDS
            EvidenceChain.verify(records) -> PASSED
            else -> FAILED
        }
    }
}
