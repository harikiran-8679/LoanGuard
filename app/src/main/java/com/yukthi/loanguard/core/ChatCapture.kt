package com.yukthi.loanguard.core

/** How a captured message is checked against what is already saved. */
enum class Dedupe {
    /** The message carries its own send time: same source, text and time anywhere is the same message. */
    MESSAGE_TIME,

    /** A history line with no time of its own: same source and text anywhere is treated as a re-post. */
    LINE_HISTORY,

    /** A single notification with no time of its own: only compared with the newest record. */
    LAST
}

/** One message as read from a notification. timestampMillis is 0 when the message has no time of its own. */
data class IncomingMessage(
    val sender: String?,
    val text: String?,
    val timestampMillis: Long = 0,
    val fromUser: Boolean = false
)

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

    /** [history] is true when the messages are lines of an inbox-style notification. */
    fun threats(messages: List<IncomingMessage>, postTime: Long, history: Boolean = false): List<CapturedThreat> =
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
                    history -> Dedupe.LINE_HISTORY
                    else -> Dedupe.LAST
                }
            )
        }
}

/** Counts threats that could not be saved, once each, even when an app re-posts them. */
class DropCounter(private val read: () -> Int, private val write: (Int) -> Unit) {
    // Held in memory only; no message content is written anywhere.
    private val seen = HashSet<String>()

    val count: Int get() = read()

    @Synchronized
    fun record(source: String, threat: CapturedThreat) {
        val time = if (threat.dedupe == Dedupe.MESSAGE_TIME) threat.timestampMillis else 0L
        if (seen.add("$source\u0000${threat.text}\u0000$time")) write(read() + 1)
    }

    @Synchronized
    fun reset() {
        seen.clear()
        write(0)
    }
}
