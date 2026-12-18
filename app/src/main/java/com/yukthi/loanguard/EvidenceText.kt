package com.yukthi.loanguard

import com.yukthi.loanguard.core.EvidenceRecord
import com.yukthi.loanguard.core.ThreatCategory
import com.yukthi.loanguard.core.ThreatClassifier
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Source used for messages the user pasted by hand. */
const val MANUAL_SOURCE = "manual"

/** Source used for a message saved from a Link Guard result. */
const val LINK_GUARD_SOURCE = "Link Guard (pasted)"

/** For these the time is when the user saved the message, not when it arrived. */
fun savedByUser(source: String): Boolean = source == MANUAL_SOURCE || source == LINK_GUARD_SOURCE

private val istFormat = DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a", Locale.ENGLISH)
    .withZone(ZoneId.of("Asia/Kolkata"))

fun formatIst(millis: Long): String = istFormat.format(Instant.ofEpochMilli(millis)) + " IST"

fun categoryLabel(category: ThreatCategory): String = when (category) {
    ThreatCategory.CONTACT_THREAT -> "Threat to contact people"
    ThreatCategory.SHAMING_OR_IMAGES -> "Photo or shaming threat"
    ThreatCategory.LEGAL_INTIMIDATION -> "Legal threat"
    ThreatCategory.PAYMENT_PRESSURE -> "Payment pressure"
    ThreatCategory.INTIMIDATION -> "Intimidation"
}

fun saveResultText(result: AddResult): String = when (result) {
    AddResult.Saved -> "Saved."
    AddResult.Duplicate -> "Already saved."
    AddResult.Unreadable -> "Could not save. The evidence file is unreadable."
    AddResult.ChainBroken -> "Could not save. The saved records were changed."
    AddResult.WriteFailed -> "Could not save. Check free space and try again."
}

class RecordDetails(val categories: List<String>, val outsideHours: Boolean)

fun details(record: EvidenceRecord): RecordDetails {
    val result = ThreatClassifier.classify(record.text, record.timestampMillis)
    return RecordDetails(
        categories = result.hits.map { categoryLabel(it.category) },
        outsideHours = !savedByUser(record.source) && result.outsideRecoveryHours == true
    )
}
