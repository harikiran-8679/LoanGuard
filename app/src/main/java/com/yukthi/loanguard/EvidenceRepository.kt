package com.yukthi.loanguard

import android.content.Context
import com.yukthi.loanguard.core.CapturedThreat
import com.yukthi.loanguard.core.Dedupe
import com.yukthi.loanguard.core.DropCounter
import com.yukthi.loanguard.core.EvidenceChain
import com.yukthi.loanguard.core.EvidenceCodec
import com.yukthi.loanguard.core.EvidenceRecord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class RepoStatus { Ok, Empty, Corrupted }

enum class AddResult { Saved, Duplicate, Unreadable, ChainBroken, WriteFailed }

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

    @Synchronized
    fun add(source: String, text: String, timestampMillis: Long, dedupe: Dedupe = Dedupe.LAST): AddResult {
        // Retry an unreadable file, so a passing Keystore error does not block capture until restart.
        if (!loaded || state.value.status == RepoStatus.Corrupted) load()
        val current = state.value
        if (current.status == RepoStatus.Corrupted) return AddResult.Unreadable
        val stored = limit(text)
        // Checked before the chain state, so a re-post of a saved message is never counted as lost.
        val duplicate = EvidenceChain.containsMessage(current.records, source, stored, timestampMillis) ||
            when (dedupe) {
                Dedupe.MESSAGE_TIME -> false
                Dedupe.LINE_HISTORY -> current.records.any { it.source == source && it.text == stored }
                Dedupe.LAST -> EvidenceChain.isDuplicateOfLast(current.records, source, stored)
            }
        if (duplicate) return AddResult.Duplicate
        if (!current.chainIntact) return AddResult.ChainBroken
        val next = EvidenceChain.append(current.records, timestampMillis, source, stored)
        try {
            store.write(EvidenceCodec.encode(next))
        } catch (e: Exception) {
            return AddResult.WriteFailed
        }
        mutableState.value = RepoState(next, chainIntact = true, status = RepoStatus.Ok)
        return AddResult.Saved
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
    private const val PREFS = "capture"
    private const val DROPPED = "dropped_count"

    private var instance: EvidenceLog? = null
    private var counter: DropCounter? = null
    private val mutableDropped = MutableStateFlow(0)

    @Synchronized
    private fun log(context: Context): EvidenceLog = instance ?: run {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        counter = DropCounter(
            read = { prefs.getInt(DROPPED, 0) },
            write = {
                prefs.edit().putInt(DROPPED, it).apply()
                mutableDropped.value = it
            }
        )
        mutableDropped.value = prefs.getInt(DROPPED, 0)
        EvidenceLog(object : EvidenceStore {
            override fun read() = SecureStorage.read(app)
            override fun write(plaintext: String) = SecureStorage.write(app, plaintext)
            override fun delete() = SecureStorage.delete(app)
        }).also { instance = it }
    }

    fun state(context: Context): StateFlow<RepoState> = log(context).state

    /** Number of threatening messages that arrived while they could not be saved. */
    fun dropped(context: Context): StateFlow<Int> {
        log(context)
        return mutableDropped.asStateFlow()
    }

    fun load(context: Context) = log(context).load()

    /** A save asked for by the user. */
    fun addThreat(context: Context, source: String, text: String, timestampMillis: Long): AddResult =
        log(context).add(source, text, timestampMillis)

    /** Automatic capture. A threat that cannot be stored is counted, without its content. */
    fun capture(context: Context, source: String, threat: CapturedThreat) {
        val result = try {
            log(context).add(source, threat.text, threat.timestampMillis, threat.dedupe)
        } catch (e: Exception) {
            AddResult.WriteFailed
        }
        if (result != AddResult.Saved && result != AddResult.Duplicate) counter?.record(source, threat)
    }

    fun clearDropped(context: Context) {
        log(context)
        counter?.reset()
    }

    fun clearAll(context: Context): Boolean {
        val cleared = log(context).clear()
        if (cleared) counter?.reset()
        return cleared
    }
}
