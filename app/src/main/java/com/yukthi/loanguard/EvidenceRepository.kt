package com.yukthi.loanguard

import android.content.Context
import com.yukthi.loanguard.core.CapturedThreat
import com.yukthi.loanguard.core.Dedupe
import com.yukthi.loanguard.core.DropCounter
import com.yukthi.loanguard.core.EvidenceChain
import com.yukthi.loanguard.core.EvidenceCodec
import com.yukthi.loanguard.core.EvidenceRecord
import com.yukthi.loanguard.core.withinWindow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class RepoStatus { Ok, Empty, Unavailable, Corrupted }

enum class AddResult { Saved, Duplicate, Unavailable, Unreadable, ChainBroken, WriteFailed }

data class RepoState(
    val records: List<EvidenceRecord> = emptyList(),
    val chainIntact: Boolean = true,
    val status: RepoStatus = RepoStatus.Empty,
    /** Damaged files that were set aside and are still on the phone. */
    val damaged: List<String> = emptyList()
) {
    /** New records are never added on top of a damaged or unreadable file. */
    val canAppend: Boolean get() = (status == RepoStatus.Ok || status == RepoStatus.Empty) && chainIntact
}

/** Where the encoded chain lives. Injectable so the logic can be tested without Android. */
interface EvidenceStore {
    fun read(): ReadResult
    fun write(plaintext: String)
    fun delete(): Boolean

    /** Moves the current file aside and returns its new name, or null if it could not. */
    fun quarantine(stamp: Long): String? = null
    fun damagedNames(): List<String> = emptyList()
    fun readDamaged(name: String): ReadResult = ReadResult.Empty
    fun deleteDamaged(): Boolean = true
}

/** Repository logic with no Android dependency. */
class EvidenceLog(private val store: EvidenceStore, private val clock: () -> Long = System::currentTimeMillis) {
    private enum class Damage { UNDECRYPTABLE, NO_KEY, CHANGED }

    private val mutableState = MutableStateFlow(RepoState())
    val state: StateFlow<RepoState> = mutableState.asStateFlow()
    private var loaded = false

    // Damage seen once and waiting for a second read to confirm it.
    private var seen: Damage? = null
    private var seenAt = 0L

    /** True when a second read after [CONFIRM_MILLIS] is needed to decide what to do with the file. */
    val needsConfirmation: Boolean
        @Synchronized get() = seen != null

    @Synchronized
    fun load() {
        var damage: Damage? = null
        var next = when (val result = store.read()) {
            ReadResult.Empty -> RepoState()
            ReadResult.TemporaryFailure -> RepoState(status = RepoStatus.Unavailable)
            ReadResult.Corrupted -> unreadable().also { damage = Damage.UNDECRYPTABLE }
            ReadResult.KeyLost -> unreadable().also { damage = Damage.NO_KEY }
            is ReadResult.Ok -> {
                val records = EvidenceCodec.decode(result.text)
                if (records == null) {
                    unreadable().also { damage = Damage.UNDECRYPTABLE }
                } else {
                    val intact = EvidenceChain.verify(records)
                    if (!intact) damage = Damage.CHANGED
                    RepoState(records, intact, if (records.isEmpty()) RepoStatus.Empty else RepoStatus.Ok)
                }
            }
        }
        val now = clock()
        if (damage == null) {
            seen = null
        } else if (damage != seen) {
            seen = damage
            seenAt = now
        } else if (now - seenAt >= CONFIRM_MILLIS && store.quarantine(now) != null) {
            seen = null
            next = RepoState()
        }
        mutableState.value = next.copy(damaged = store.damagedNames())
        loaded = true
    }

    private fun unreadable() = RepoState(chainIntact = false, status = RepoStatus.Corrupted)

    @Synchronized
    fun add(source: String, text: String, timestampMillis: Long, dedupe: Dedupe = Dedupe.LAST): AddResult {
        // Read again after any problem, so a passing Keystore error does not block capture until restart.
        if (!loaded || !state.value.canAppend) load()
        val current = state.value
        if (current.status == RepoStatus.Unavailable) return AddResult.Unavailable
        if (current.status == RepoStatus.Corrupted) return AddResult.Unreadable
        val stored = limit(text)
        // Checked before the chain state, so a re-post of a saved message is never counted as lost.
        if (isRepost(current.records, source, stored, timestampMillis, dedupe)) return AddResult.Duplicate
        if (!current.chainIntact) return AddResult.ChainBroken
        val next = EvidenceChain.append(current.records, timestampMillis, source, stored)
        try {
            store.write(EvidenceCodec.encode(next))
        } catch (e: Exception) {
            return AddResult.WriteFailed
        }
        mutableState.value = RepoState(next, chainIntact = true, status = RepoStatus.Ok, damaged = current.damaged)
        return AddResult.Saved
    }

    private fun isRepost(
        records: List<EvidenceRecord>, source: String, text: String, time: Long, dedupe: Dedupe
    ): Boolean = when (dedupe) {
        // Two identical new lines in one post share a time, and both are real.
        Dedupe.NEW_LINE -> false
        Dedupe.MESSAGE_TIME -> EvidenceChain.containsMessage(records, source, text, time)
        Dedupe.LINE_HISTORY -> records.any {
            it.source == source && it.text == text && withinWindow(time, it.timestampMillis, LINE_WINDOW_MILLIS)
        }
        Dedupe.LAST -> EvidenceChain.containsMessage(records, source, text, time) ||
            (EvidenceChain.isDuplicateOfLast(records, source, text) &&
                withinWindow(time, records.last().timestampMillis, REPOST_WINDOW_MILLIS))
    }

    /** Records inside a set-aside file, when it can still be decrypted and decoded. */
    fun damagedRecords(name: String): List<EvidenceRecord>? =
        (store.readDamaged(name) as? ReadResult.Ok)?.let { EvidenceCodec.decode(it.text) }

    /** Removes the current records. Set-aside files stay until [deleteDamaged]. */
    @Synchronized
    fun clear(): Boolean {
        if (!store.delete()) return false
        seen = null
        mutableState.value = RepoState(damaged = store.damagedNames())
        loaded = true
        return true
    }

    @Synchronized
    fun deleteDamaged(): Boolean {
        val done = store.deleteDamaged()
        mutableState.value = state.value.copy(damaged = store.damagedNames())
        return done
    }

    companion object {
        const val MAX_TEXT = 2000
        const val CONFIRM_MILLIS = 3_000L
        const val REPOST_WINDOW_MILLIS = 10 * 60_000L
        const val LINE_WINDOW_MILLIS = 24 * 60 * 60_000L

        /** At most [MAX_TEXT] characters of the message, followed by a visible note when some were cut. */
        fun limit(text: String): String {
            if (text.length <= MAX_TEXT) return text
            // Do not cut an emoji or other surrogate pair in half.
            val end = if (text[MAX_TEXT - 1].isHighSurrogate()) MAX_TEXT - 1 else MAX_TEXT
            return text.substring(0, end) + "\n[truncated: original ${text.length} characters]"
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
            override fun quarantine(stamp: Long) = SecureStorage.quarantine(app, stamp)
            override fun damagedNames() = SecureStorage.damagedNames(app)
            override fun readDamaged(name: String) = SecureStorage.readDamaged(app, name)
            override fun deleteDamaged() = SecureStorage.deleteDamaged(app)
        }).also { instance = it }
    }

    fun state(context: Context): StateFlow<RepoState> = log(context).state

    /** Number of threatening messages that arrived while they could not be saved. */
    fun dropped(context: Context): StateFlow<Int> {
        log(context)
        return mutableDropped.asStateFlow()
    }

    fun load(context: Context) = log(context).load()

    fun needsConfirmation(context: Context): Boolean = log(context).needsConfirmation

    fun damagedRecords(context: Context, name: String) = log(context).damagedRecords(name)

    fun deleteDamaged(context: Context): Boolean = log(context).deleteDamaged()

    /** A save asked for by the user. */
    fun addThreat(context: Context, source: String, text: String, timestampMillis: Long): AddResult =
        log(context).add(source, text, timestampMillis)

    /** Automatic capture. A threat that cannot be stored is counted, without its content. */
    fun capture(context: Context, source: String, threat: CapturedThreat) {
        val result = try {
            val log = log(context)
            fun save() = log.add(source, threat.text, threat.timestampMillis, threat.dedupe)
            var first = save()
            // Damage must be seen twice before the file is set aside. This runs on the capture thread.
            if (first != AddResult.Saved && first != AddResult.Duplicate && log.needsConfirmation) {
                Thread.sleep(EvidenceLog.CONFIRM_MILLIS)
                first = save()
            }
            first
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
