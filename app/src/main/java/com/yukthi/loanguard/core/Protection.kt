package com.yukthi.loanguard.core

/** The Protection Mode steps, in the order they are shown. Never reorder: saved ticks use [ordinal]. */
enum class ProtectStep {
    EVIDENCE, APP_INFO, PERMISSIONS, ACCESSIBILITY_OVERLAY, UNKNOWN_APPS, UNINSTALL, ACCOUNTS, REPORT
}

/**
 * Which steps the user has ticked. Self-reported: a tick says what the user marked, not what the phone did.
 * Only this bitmask is saved, never app names or message content.
 */
data class ProtectionProgress(val bits: Int = 0) {
    init {
        require(bits in 0..ALL) { "bits out of range" }
    }

    fun isDone(step: ProtectStep): Boolean = bits and (1 shl step.ordinal) != 0

    fun toggle(step: ProtectStep): ProtectionProgress = ProtectionProgress(bits xor (1 shl step.ordinal))

    val done: Int get() = Integer.bitCount(bits)

    val total: Int get() = TOTAL

    fun reset(): ProtectionProgress = ProtectionProgress()

    /** The text that is saved. */
    fun save(): String = bits.toString()

    companion object {
        val TOTAL = ProtectStep.entries.size
        val ALL = (1 shl TOTAL) - 1

        /** Unknown, empty or damaged saved text gives no ticks instead of a crash. */
        fun restore(saved: String?): ProtectionProgress {
            val n = saved?.trim()?.toIntOrNull() ?: return ProtectionProgress()
            return if (n in 0..ALL) ProtectionProgress(n) else ProtectionProgress()
        }
    }
}

/** Sensitive access a suspicious app can hold, as the phone reports it. */
enum class SensitiveAccess(val permissions: List<String>) {
    CONTACTS(listOf("READ_CONTACTS", "WRITE_CONTACTS", "GET_ACCOUNTS")),
    SMS(listOf("READ_SMS", "RECEIVE_SMS", "SEND_SMS", "RECEIVE_MMS")),
    CALL_LOG(listOf("READ_CALL_LOG", "WRITE_CALL_LOG", "PROCESS_OUTGOING_CALLS")),
    PHONE(listOf("READ_PHONE_STATE", "READ_PHONE_NUMBERS", "CALL_PHONE")),
    PHOTOS_FILES(
        listOf(
            "READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE", "READ_MEDIA_IMAGES", "READ_MEDIA_VIDEO",
            "READ_MEDIA_VISUAL_USER_SELECTED"
        )
    ),
    CAMERA(listOf("CAMERA")),
    MICROPHONE(listOf("RECORD_AUDIO")),
    LOCATION(listOf("ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "ACCESS_BACKGROUND_LOCATION")),
    CALENDAR(listOf("READ_CALENDAR", "WRITE_CALENDAR"));

    companion object {
        /** The groups with at least one allowed permission, in a fixed order. */
        fun allowed(granted: Set<String>): List<SensitiveAccess> {
            val names = granted.filter { it.startsWith("android.permission.") }
                .map { it.removePrefix("android.permission.") }.toSet()
            return entries.filter { group -> group.permissions.any { it in names } }
        }
    }
}
