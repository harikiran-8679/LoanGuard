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
        // For a pasted message the time is when it was saved, not when it arrived.
        outsideHours = record.source != MANUAL_SOURCE && result.outsideRecoveryHours == true
    )
}
