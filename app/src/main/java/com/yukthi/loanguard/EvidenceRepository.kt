package com.yukthi.loanguard

import android.content.Context
import com.yukthi.loanguard.core.EvidenceChain
import com.yukthi.loanguard.core.EvidenceCodec
import com.yukthi.loanguard.core.EvidenceRecord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class RepoStatus { Ok, Empty, Corrupted }

data class RepoState(
    val records: List<EvidenceRecord> = emptyList(),
    val chainIntact: Boolean = true,
    val status: RepoStatus = RepoStatus.Empty
) {
    /** New records are never added on top of a damaged or unreadable file. */
    val canAppend: Boolean get() = status != RepoStatus.Corrupted && chainIntact
}

/** Where the encoded chain lives. Injectable so the logic can be tested without Android. */
interface EvidenceStore {
    fun read(): ReadResult
    fun write(plaintext: String)
    fun delete(): Boolean
}

/** Repository logic with no Android dependency. */
class EvidenceLog(private val store: EvidenceStore) {
    private val mutableState = MutableStateFlow(RepoState())
    val state: StateFlow<RepoState> = mutableState.asStateFlow()
    private var loaded = false

    @Synchronized
    fun load() {
        mutableState.value = when (val result = store.read()) {
            ReadResult.Empty -> RepoState()
            ReadResult.Corrupted -> RepoState(chainIntact = false, status = RepoStatus.Corrupted)
            is ReadResult.Ok -> {
                val records = EvidenceCodec.decode(result.text)
                when {
                    records == null -> RepoState(chainIntact = false, status = RepoStatus.Corrupted)
                    else -> RepoState(
                        records = records,
                        chainIntact = EvidenceChain.verify(records),
                        status = if (records.isEmpty()) RepoStatus.Empty else RepoStatus.Ok
                    )
                }
            }
        }
        loaded = true
    }

    /** False if nothing was saved: duplicate of the last record, damaged file, or a failed write. */
    @Synchronized
    fun add(source: String, text: String, timestampMillis: Long): Boolean {
        // Retry an unreadable file, so a passing Keystore error does not block capture until restart.
        if (!loaded || state.value.status == RepoStatus.Corrupted) load()
        val current = state.value
        if (!current.canAppend) return false
        val stored = limit(text)
        if (EvidenceChain.isDuplicateOfLast(current.records, source, stored)) return false
        val next = EvidenceChain.append(current.records, timestampMillis, source, stored)
        try {
            store.write(EvidenceCodec.encode(next))
        } catch (e: Exception) {
            return false
        }
        mutableState.value = RepoState(next, chainIntact = true, status = RepoStatus.Ok)
        return true
    }

    @Synchronized
    fun clear(): Boolean {
        if (!store.delete()) return false
        mutableState.value = RepoState()
        loaded = true
        return true
    }

    companion object {
        const val MAX_TEXT = 2000

        fun limit(text: String): String {
            if (text.length <= MAX_TEXT) return text
            // Do not cut an emoji or other surrogate pair in half.
            val end = if (text[MAX_TEXT - 1].isHighSurrogate()) MAX_TEXT - 1 else MAX_TEXT
            return text.substring(0, end)
        }
    }
}

/** App-wide instance shared by the UI and the notification service. */
object EvidenceRepository {
    private var instance: EvidenceLog? = null

    @Synchronized
    private fun log(context: Context): EvidenceLog = instance ?: run {
        val app = context.applicationContext
        EvidenceLog(object : EvidenceStore {
            override fun read() = SecureStorage.read(app)
            override fun write(plaintext: String) = SecureStorage.write(app, plaintext)
            override fun delete() = SecureStorage.delete(app)
        }).also { instance = it }
    }

    fun state(context: Context): StateFlow<RepoState> = log(context).state

    fun load(context: Context) = log(context).load()

    fun addThreat(context: Context, source: String, text: String, timestampMillis: Long): Boolean =
        log(context).add(source, text, timestampMillis)

    fun clearAll(context: Context): Boolean = log(context).clear()
}
