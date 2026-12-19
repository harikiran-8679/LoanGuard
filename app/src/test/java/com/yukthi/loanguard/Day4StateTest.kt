package com.yukthi.loanguard

import com.yukthi.loanguard.core.AppRiskScorer
import com.yukthi.loanguard.core.ChatCapture
import com.yukthi.loanguard.core.CheckView
import com.yukthi.loanguard.core.DirectoryLoad
import com.yukthi.loanguard.core.DirectoryStatus
import com.yukthi.loanguard.core.EvidenceChain
import com.yukthi.loanguard.core.EvidenceCodec
import com.yukthi.loanguard.core.EvidenceRecord
import com.yukthi.loanguard.core.IncomingMessage
import com.yukthi.loanguard.core.InstalledApp
import com.yukthi.loanguard.core.LineHistory
import com.yukthi.loanguard.core.LinkAnalyzer
import com.yukthi.loanguard.core.checkView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.AEADBadTagException

private const val MINUTE = 60_000L
private const val DAY = 24 * 60 * MINUTE
private const val THREAT = "Pay now or we will call all your contacts"

private class DiskStore(var file: ReadResult = ReadResult.Empty) : EvidenceStore {
    val damaged = LinkedHashMap<String, ReadResult>()
    override fun read() = file
    override fun write(plaintext: String) { file = ReadResult.Ok(plaintext) }
    override fun delete(): Boolean { file = ReadResult.Empty; return true }
    override fun quarantine(stamp: Long): String {
        val name = "evidence.bin.damaged-$stamp"
        damaged[name] = file
        file = ReadResult.Empty
        return name
    }
    override fun damagedNames() = damaged.keys.toList()
    override fun readDamaged(name: String) = damaged[name] ?: ReadResult.Empty
    override fun deleteDamaged(): Boolean { damaged.clear(); return true }
}

class StorageOutcomeTest {
    private var now = 1_000_000L
    private fun log(store: DiskStore) = EvidenceLog(store) { now }
    private val oneRecord = EvidenceCodec.encode(EvidenceChain.append(emptyList(), 1L, "SMS", "first"))

    @Test
    fun temporaryFailureNeverMovesTheFileAndRecovers() {
        val store = DiskStore(ReadResult.TemporaryFailure)
        val log = log(store)
        assertEquals(AddResult.Unavailable, log.add("SMS", THREAT, now))
        now += DAY
        assertEquals(AddResult.Unavailable, log.add("SMS", THREAT, now))
        assertEquals(RepoStatus.Unavailable, log.state.value.status)
        assertFalse(log.needsConfirmation)
        assertTrue(store.damaged.isEmpty())
        store.file = ReadResult.Ok(oneRecord)
        assertEquals(AddResult.Saved, log.add("SMS", THREAT, now))
        assertEquals(2, log.state.value.records.size)
    }

    private fun confirmsThenStartsANewList(bad: ReadResult) {
        val store = DiskStore(bad)
        val log = log(store)
        log.load()
        assertEquals(RepoStatus.Corrupted, log.state.value.status)
        now += 500
        assertEquals(AddResult.Unreadable, log.add("SMS", THREAT, now))
        assertTrue("moved too early", store.damaged.isEmpty())
        now += EvidenceLog.CONFIRM_MILLIS
        assertEquals(AddResult.Saved, log.add("SMS", THREAT, now))
        assertEquals(1, log.state.value.damaged.size)
        assertEquals(bad, store.damaged.values.single())
        assertEquals(1, log.state.value.records.size)
    }

    @Test
    fun damageSeenTwiceIsSetAside() = confirmsThenStartsANewList(ReadResult.Corrupted)

    @Test
    fun aLostKeySeenTwiceIsSetAside() = confirmsThenStartsANewList(ReadResult.KeyLost)

    @Test
    fun anUnknownFormatSeenTwiceIsSetAside() = confirmsThenStartsANewList(ReadResult.Ok("something else"))

    @Test
    fun damageThatDoesNotRepeatIsForgotten() {
        val store = DiskStore(ReadResult.Corrupted)
        val log = log(store)
        log.load()
        store.file = ReadResult.TemporaryFailure
        now += DAY
        log.load()
        store.file = ReadResult.Corrupted
        log.load()
        assertTrue(store.damaged.isEmpty())
    }

    @Test
    fun aBrokenChainIsKeptAndCanStillBeExported() {
        val edited = EvidenceCodec.decode(oneRecord)!!.map { it.copy(text = "edited") }
        val store = DiskStore(ReadResult.Ok(EvidenceCodec.encode(edited)))
        val log = log(store)
        log.load()
        assertFalse(log.state.value.chainIntact)
        now += EvidenceLog.CONFIRM_MILLIS
        log.load()
        val name = log.state.value.damaged.single()
        val old = log.damagedRecords(name)!!
        assertEquals("edited", old.single().text)
        assertFalse(EvidenceChain.verify(old))
        assertTrue(log.state.value.records.isEmpty() && log.state.value.chainIntact)
    }

    @Test
    fun deleteAllKeepsDamagedCopiesUntilAskedAgain() {
        val store = DiskStore(ReadResult.KeyLost)
        val log = log(store)
        log.load()
        now += EvidenceLog.CONFIRM_MILLIS
        log.load()
        assertTrue(log.clear())
        assertEquals(1, log.state.value.damaged.size)
        assertTrue(log.deleteDamaged())
        assertTrue(log.state.value.damaged.isEmpty())
    }

    @Test
    fun onlyAFailedTagCountsAsDamage() {
        assertEquals(ReadResult.Corrupted, decryptFailure(AEADBadTagException()))
        for (e in listOf(java.io.IOException(), java.security.KeyStoreException(), java.security.ProviderException(), IllegalStateException())) {
            assertEquals(ReadResult.TemporaryFailure, decryptFailure(e))
        }
    }
}

class RepeatedIncidentTest {
    private val history = LineHistory()
    private val log = EvidenceLog(DiskStore())

    private fun post(key: String, lines: List<String>, time: Long, memory: LineHistory = history) {
        val added = memory.newLines(key, lines)
        val messages = (added ?: lines).map { IncomingMessage("Agent", it) }
        for (t in ChatCapture.threats(messages, time, history = true, newLines = added != null)) {
            log.add("SMS", t.text, t.timestampMillis, t.dedupe)
        }
    }

    private val count get() = log.state.value.records.size

    @Test
    fun aRepostWithOneNewLineAddsOnlyThatLine() {
        post("k", listOf(THREAT), 1000)
        post("k", listOf(THREAT, "hello"), 2000)
        post("k", listOf(THREAT, "hello", "Last warning, we will make your photos viral"), 3000)
        assertEquals(2, count)
    }

    @Test
    fun theSameLineOnTwoDaysIsTwoIncidents() {
        post("a", listOf(THREAT), 1000)
        post("b", listOf(THREAT), 1000 + 2 * DAY)
        assertEquals(2, count)
    }

    @Test
    fun afterARestartTheSameLineWithinADayIsARepost() {
        post("k", listOf(THREAT), 1000)
        post("k", listOf(THREAT), 1000 + MINUTE, memory = LineHistory())
        assertEquals(1, count)
        post("k", listOf(THREAT), 1000 + 2 * DAY, memory = LineHistory())
        assertEquals(2, count)
    }

    @Test
    fun aSecondIdenticalLineCountsAgain() {
        post("k", listOf(THREAT), 1000)
        post("k", listOf(THREAT, THREAT), 2000)
        assertEquals(2, count)
        post("k", listOf(THREAT, THREAT), 3000)
        assertEquals(2, count)
    }

    @Test
    fun aSingleNotificationRepeatsOnlyAfterTenMinutes() {
        log.add("SMS", THREAT, 0)
        assertEquals(AddResult.Duplicate, log.add("SMS", THREAT, 9 * MINUTE))
        assertEquals(AddResult.Saved, log.add("SMS", THREAT, 11 * MINUTE))
    }

    @Test
    fun onlyAHundredNotificationsAreRemembered() {
        val small = LineHistory(2)
        small.newLines("a", listOf("x"))
        small.newLines("b", listOf("x"))
        small.newLines("c", listOf("x"))
        assertNull(small.newLines("a", listOf("x")))
        assertEquals(emptyList<String>(), small.newLines("c", listOf("x")))
    }
}

class ScreenStateTest {
    @Test
    fun aVerdictBelongsOnlyToTheTextItWasMadeFrom() {
        assertEquals(CheckView.NOTHING, checkView("loan", null))
        assertEquals(CheckView.CURRENT, checkView("loan", "loan"))
        assertEquals(CheckView.STALE, checkView("loan!", "loan"))
        assertEquals(CheckView.STALE, checkView("", "loan"))
    }

    @Test
    fun aDirectoryThatDidNotLoadCountsAgainstNothing() {
        val failed = DirectoryLoad.from { throw java.io.IOException() }
        assertEquals(DirectoryStatus.FAILED, failed.status)
        assertNull(failed.directory)
        assertEquals(DirectoryStatus.EMPTY, DirectoryLoad.from { "" }.status)
        val app = InstalledApp("com.x.loan", "Fast Loan", null, false, emptySet(), emptySet())
        val empty = com.yukthi.loanguard.core.RbiDirectory(emptyList())
        for (d in listOf(failed.directory, empty)) {
            assertTrue(AppRiskScorer.assess(app, d).result.findings.none { it.code == "NOT_IN_DIRECTORY" })
            assertTrue(LinkAnalyzer.analyze("Install FastRupee for a loan", d).findings.none { it.code == "NAMED_APP_NOT_IN_DIRECTORY" })
        }
    }

    private fun record(source: String, text: String) = EvidenceRecord(0, 0, source, text, "", "")

    @Test
    fun aLinkGuardRecordIsNotTaggedByTheThreatRules() {
        val tags = details(record(LINK_GUARD_SOURCE, "Pay Rs 99 processing fee for your loan, bit.ly/x1")).categories
        assertTrue(tags.toString(), tags.first().startsWith("Link Guard: "))
        assertFalse(details(record(LINK_GUARD_SOURCE, "hello")).outsideHours)
    }

    @Test
    fun theSenderNameAndTruncationNoteAreNotClassified() {
        val r = record("Chat (notification)", "Police Case Desk: see you tomorrow")
        assertEquals("see you tomorrow", messageText(r))
        assertTrue(details(r).categories.isEmpty())
        val long = EvidenceLog.limit("a".repeat(2500))
        assertTrue(long.endsWith("\n[truncated: original 2500 characters]"))
        assertEquals(2000, messageText(record(MANUAL_SOURCE, long)).length)
        assertEquals("short", EvidenceLog.limit("short"))
    }
}
