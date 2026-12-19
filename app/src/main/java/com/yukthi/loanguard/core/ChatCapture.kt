package com.yukthi.loanguard.core

/** How a captured message is checked against what is already saved. */
enum class Dedupe {
    /** The message carries its own send time: same source, text and time anywhere is the same message. */
    MESSAGE_TIME,

    /**
     * A history line with no time of its own, when the earlier post of its notification is not known:
     * the same source and text within the last 24 hours is treated as a re-post.
     */
    LINE_HISTORY,

    /** A line that was not in the earlier post of the same notification, so it is a new message. */
    NEW_LINE,

    /** A single notification with no time of its own: a re-post only if the newest record is recent. */
    LAST
}

/** One message as read from a notification. timestampMillis is 0 when the message has no time of its own. */
data class IncomingMessage(
    val sender: String?,
    val text: String?,
    val timestampMillis: Long = 0,
    val fromUser: Boolean = false
)

/**
 * True when [time] and [savedTime] are less than [windowMillis] apart, in either order. A notification can arrive
 * late and the phone's clock can move backwards, so the difference may be negative.
 */
fun withinWindow(time: Long, savedTime: Long, windowMillis: Long): Boolean {
    val apart = if (time >= savedTime) time - savedTime else savedTime - time
    // A gap too large for a Long wraps to a negative number, which is never within a window.
    return apart in 0 until windowMillis
}

data class CapturedThreat(val text: String, val timestampMillis: Long, val dedupe: Dedupe)

/** Decides which messages of one notification are threats worth saving. */
object ChatCapture {
    /** "Group (3 messages)" changes on every new message, which would defeat duplicate detection. */
    private val countSuffix = Regex("\\s*\\(\\d+\\s+(new\\s+)?messages?\\)\\s*$", RegexOption.IGNORE_CASE)

    fun source(appLabel: String, conversationTitle: String?): String {
        val title = conversationTitle?.replace(countSuffix, "")?.trim().orEmpty()
        val base = "$appLabel (notification)"
        return if (title.isEmpty()) base else "$base - $title"
    }

    /**
     * [history] is true when the messages are lines of an inbox-style notification, and [newLines] when
     * they are already known to be new since that notification's last post.
     */
    fun threats(
        messages: List<IncomingMessage>, postTime: Long, history: Boolean = false, newLines: Boolean = false
    ): List<CapturedThreat> =
        messages.mapNotNull { m ->
            val body = m.text?.trim().orEmpty()
            if (m.fromUser || body.isEmpty()) return@mapNotNull null
            val time = if (m.timestampMillis > 0) m.timestampMillis else postTime
            if (!ThreatClassifier.classify(body, time).isThreat) return@mapNotNull null
            val sender = m.sender?.trim().orEmpty()
            CapturedThreat(
                text = if (sender.isEmpty()) body else "$sender: $body",
                timestampMillis = time,
                dedupe = when {
                    m.timestampMillis > 0 -> Dedupe.MESSAGE_TIME
                    history && newLines -> Dedupe.NEW_LINE
                    history -> Dedupe.LINE_HISTORY
                    else -> Dedupe.LAST
                }
            )
        }
}

/** Counts threats that could not be saved, once each, even when an app re-posts them. */
class DropCounter(private val read: () -> Int, private val write: (Int) -> Unit) {
    // Digests only, held in memory: no message words are kept.
    private val seen = HashSet<String>()

    val count: Int get() = read()

    @Synchronized
    fun record(source: String, threat: CapturedThreat) {
        val timed = threat.dedupe == Dedupe.MESSAGE_TIME || threat.dedupe == Dedupe.NEW_LINE
        val time = if (timed) threat.timestampMillis else 0L
        if (seen.add(digest(source, threat.text, time.toString()))) write(read() + 1)
    }

    @Synchronized
    fun reset() {
        seen.clear()
        write(0)
    }
}

/**
 * Remembers, in memory, the lines of each inbox-style notification's last post, as digests.
 * Bounded to [capacity] notifications.
 */
class LineHistory(private val capacity: Int = 100) {
    private val posts = object : LinkedHashMap<String, List<String>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<String>>?) = size > capacity
    }

    /**
     * Returns the lines that are new compared with the previous post of [key], counting repeats, so a line
     * that now appears twice is new once. Null when there is no previous post to compare with.
     */
    @Synchronized
    fun newLines(key: String, lines: List<String>): List<String>? {
        val before = posts.put(key, lines.map { digest(it) }) ?: return null
        val left = before.groupingBy { it }.eachCount().toMutableMap()
        return lines.filter {
            val d = digest(it)
            val n = left[d] ?: 0
            if (n > 0) left[d] = n - 1
            n == 0
        }
    }
}
