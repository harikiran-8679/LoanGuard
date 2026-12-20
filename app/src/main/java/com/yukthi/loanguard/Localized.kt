package com.yukthi.loanguard

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import com.yukthi.loanguard.core.Access
import com.yukthi.loanguard.core.AppReport
import com.yukthi.loanguard.core.Exposure
import com.yukthi.loanguard.core.Finding
import com.yukthi.loanguard.core.ResultSummary
import com.yukthi.loanguard.core.RiskLevel
import com.yukthi.loanguard.core.SafetyStep
import com.yukthi.loanguard.core.Situation
import com.yukthi.loanguard.core.ThreatCategory
import com.yukthi.loanguard.core.Verdict

/**
 * Turns the stable codes from core (finding codes, enums, step ids) into text in the app's language.
 * core keeps its English text as a fallback, so an unknown code still shows something.
 * Names, hosts, packages and lender lists are passed through unchanged.
 */
object Localized {
    /** The string for a finding, or null when the code is not known here. */
    @StringRes
    fun findingRes(f: Finding): Int? = when (f.code) {
        "ADVANCE_FEE" -> R.string.finding_advance_fee
        "OTP_REQUEST" -> R.string.finding_otp_request
        "RBI_APPROVED_CLAIM" -> R.string.finding_rbi_approved_claim
        "RBI_REGULATED_CLAIM" -> R.string.finding_rbi_regulated_claim
        "CONTACT_ACCESS" -> R.string.finding_contact_access
        "NO_DOCS" -> R.string.finding_no_docs
        "INSTANT_HOOK" -> R.string.finding_instant_hook
        "KYC_PHISH" -> R.string.finding_kyc_phish
        "URGENCY" -> R.string.finding_urgency
        "APK_FILE_MENTION" -> R.string.finding_apk_file_mention
        "COMBO_FEE_APK" -> R.string.finding_combo_fee_apk
        "COMBO_FEE_LINK" -> R.string.finding_combo_fee_link
        "DIRECTORY_NAME_MATCH" ->
            if (f.args.getOrNull(1) == "SEVERAL") R.string.finding_directory_name_match_several
            else R.string.finding_directory_name_match
        "KNOWN_LENDER_NAMED" -> R.string.finding_known_lender_named
        "NAMED_APP_NOT_IN_DIRECTORY" -> R.string.finding_named_app_not_in_directory
        "NO_LENDER_NAMED" -> R.string.finding_no_lender_named
        "LENDER_UNVERIFIABLE" -> R.string.finding_lender_unverifiable
        "APPROVAL_LINK_UNNAMED" -> R.string.finding_approval_link_unnamed
        "KYC_LINK_UNNAMED" -> R.string.finding_kyc_link_unnamed
        "PLAIN_HTTP" -> R.string.finding_plain_http
        "APK_LINK" -> R.string.finding_apk_link
        "SHORT_LINK" -> R.string.finding_short_link
        "IP_HOST" -> R.string.finding_ip_host
        "ODD_TLD" -> R.string.finding_odd_tld
        "PUNYCODE_HOST" -> R.string.finding_punycode_host
        "USERINFO_LINK" -> R.string.finding_userinfo_link
        "LOOKALIKE_HOST" -> R.string.finding_lookalike_host
        "REMOTE_ACCESS" -> R.string.finding_remote_access
        "PIN_REQUEST" -> R.string.finding_pin_request
        "INSTALLER_UNKNOWN" -> R.string.finding_installer_unknown
        "INSTALLER_OTHER" -> R.string.finding_installer_other
        "LOAN_LIKE" -> R.string.finding_loan_like
        "COMBO_PATTERN" -> R.string.finding_combo_pattern
        "PERMISSION_COMBO" -> R.string.finding_permission_combo
        "NOT_IN_DIRECTORY" -> R.string.finding_not_in_directory
        "IN_DIRECTORY" ->
            if (f.args.firstOrNull() == "PACKAGE_MATCH") R.string.finding_in_directory_package
            else R.string.finding_in_directory_name
        "NAME_MATCH_SEVERAL_LENDERS" -> R.string.finding_name_match_several_lenders
        "NAME_COPY_DIFFERENT_PACKAGE" -> R.string.finding_name_copy_different_package
        "PERM_READ_CONTACTS" -> R.string.finding_perm_read_contacts
        "PERM_READ_SMS" -> R.string.finding_perm_read_sms
        "PERM_RECEIVE_SMS" -> R.string.finding_perm_receive_sms
        "PERM_READ_CALL_LOG" -> R.string.finding_perm_read_call_log
        "PERM_READ_MEDIA_IMAGES" -> R.string.finding_perm_read_media_images
        "PERM_READ_EXTERNAL_STORAGE" -> R.string.finding_perm_read_external_storage
        "PERM_ACCESS_FINE_LOCATION" -> R.string.finding_perm_access_fine_location
        "PERM_RECORD_AUDIO" -> R.string.finding_perm_record_audio
        "REQ_SYSTEM_ALERT_WINDOW" -> R.string.finding_req_system_alert_window
        "REQ_REQUEST_INSTALL_PACKAGES" -> R.string.finding_req_request_install_packages
        else -> null
    }

    /** "lender: X" or "lenders: X, Y" from the SEVERAL/ONE flag and the list, which is not translated. */
    private fun who(res: Resources, several: String?, list: String?): String =
        res.getString(if (several == "SEVERAL") R.string.dir_lenders else R.string.dir_lender, list.orEmpty())

    private fun unknown(res: Resources, flag: String?): String =
        if (flag == "UNKNOWN") res.getString(R.string.dir_package_unknown) else ""

    /** The values to put into the finding's string, in placeholder order. */
    fun findingArgs(res: Resources, f: Finding): Array<Any> {
        val a = f.args
        return when (f.code) {
            "DIRECTORY_NAME_MATCH" -> arrayOf(a.getOrElse(0) { "" }, who(res, a.getOrNull(1), a.getOrNull(2)))
            "IN_DIRECTORY" ->
                if (a.firstOrNull() == "PACKAGE_MATCH") arrayOf(who(res, a.getOrNull(1), a.getOrNull(2)))
                else arrayOf(who(res, a.getOrNull(1), a.getOrNull(2)), unknown(res, a.getOrNull(3)))
            "NAME_MATCH_SEVERAL_LENDERS" -> arrayOf(who(res, a.getOrNull(1), a.getOrNull(2)), unknown(res, a.getOrNull(3)))
            "NAME_COPY_DIFFERENT_PACKAGE" -> arrayOf(a.getOrElse(0) { "" }, who(res, a.getOrNull(1), a.getOrNull(2)))
            else -> a.toTypedArray()
        }
    }

    /** Day 11 (E): the string for [f] on a result with heading [verdict]; neutral lender wording on the lowest two. */
    @StringRes
    fun findingRes(f: Finding, verdict: Verdict?): Int? =
        if (verdict != null && ResultSummary.neutralFindingWording(f, verdict)) when (f.code) {
            "NO_LENDER_NAMED" -> R.string.finding_no_lender_named_neutral
            else -> R.string.finding_lender_unverifiable_neutral
        } else findingRes(f)

    fun finding(res: Resources, f: Finding, verdict: Verdict? = null): String {
        val id = findingRes(f, verdict) ?: return f.explanation
        return try {
            res.getString(id, *findingArgs(res, f))
        } catch (e: Exception) {
            f.explanation
        }
    }

    @StringRes
    fun identityRes(code: String?): Int? = when (code) {
        "PACKAGE_MATCH" -> R.string.identity_package_match
        "NAME_DIFFERENT_PACKAGE" -> R.string.identity_name_different_package
        "NOT_FOUND" -> R.string.identity_not_found
        "SEVERAL_LENDERS" -> R.string.identity_several_lenders
        "NAME_DIFFERS_OR_UNKNOWN" -> R.string.identity_name_differs_or_unknown
        "UNAVAILABLE" -> R.string.identity_unavailable
        else -> null
    }

    fun identity(res: Resources, r: AppReport): String? {
        val note = r.identityNote ?: return null
        val id = identityRes(r.identityNoteCode) ?: return note
        val a = r.identityArgs
        return try {
            res.getString(id, who(res, a.getOrNull(0), a.getOrNull(1)), unknown(res, a.getOrNull(2)))
        } catch (e: Exception) {
            note
        }
    }

    @StringRes
    fun exposureRes(e: Exposure): Int? {
        val name = e.permission.substringAfterLast('.')
        return when (e.access) {
            Access.ALLOWED -> when (name) {
                "READ_CONTACTS" -> R.string.exposure_allowed_read_contacts
                "READ_SMS" -> R.string.exposure_allowed_read_sms
                "RECEIVE_SMS" -> R.string.exposure_allowed_receive_sms
                "READ_CALL_LOG" -> R.string.exposure_allowed_read_call_log
                "READ_MEDIA_IMAGES" -> R.string.exposure_allowed_read_media_images
                "READ_EXTERNAL_STORAGE" -> R.string.exposure_allowed_read_external_storage
                "ACCESS_FINE_LOCATION" -> R.string.exposure_allowed_access_fine_location
                "RECORD_AUDIO" -> R.string.exposure_allowed_record_audio
                else -> null
            }
            Access.ASKED_ONLY -> when (name) {
                "READ_CONTACTS" -> R.string.exposure_asked_read_contacts
                "READ_SMS" -> R.string.exposure_asked_read_sms
                "RECEIVE_SMS" -> R.string.exposure_asked_receive_sms
                "READ_CALL_LOG" -> R.string.exposure_asked_read_call_log
                "READ_MEDIA_IMAGES" -> R.string.exposure_asked_read_media_images
                "READ_EXTERNAL_STORAGE" -> R.string.exposure_asked_read_external_storage
                "ACCESS_FINE_LOCATION" -> R.string.exposure_asked_access_fine_location
                "RECORD_AUDIO" -> R.string.exposure_asked_record_audio
                else -> null
            }
            Access.SPECIAL -> when (name) {
                "SYSTEM_ALERT_WINDOW" -> R.string.exposure_special_system_alert_window
                "REQUEST_INSTALL_PACKAGES" -> R.string.exposure_special_request_install_packages
                "AccessibilityService" -> R.string.exposure_special_accessibility
                else -> null
            }
        }
    }

    /** Falls back to the English line built from core's wording. */
    fun exposure(res: Resources, e: Exposure): String = exposureRes(e)?.let { res.getString(it) } ?: when (e.access) {
        Access.ALLOWED -> "Allowed: ${e.what}."
        Access.ASKED_ONLY -> "Asked for, not allowed now: ${e.what}."
        Access.SPECIAL -> "Asks for the ability to ${e.what}. LoanGuard cannot tell if this is switched on: check in Settings."
    }

    @StringRes
    fun levelRes(level: RiskLevel): Int = when (level) {
        RiskLevel.HIGH -> R.string.level_high
        RiskLevel.MEDIUM -> R.string.level_medium
        RiskLevel.LOW -> R.string.level_low
    }

    @StringRes
    fun adviceRes(level: RiskLevel): Int = when (level) {
        RiskLevel.HIGH -> R.string.advice_high
        RiskLevel.MEDIUM -> R.string.advice_medium
        RiskLevel.LOW -> R.string.advice_low
    }

    @StringRes
    fun categoryRes(c: ThreatCategory): Int = when (c) {
        ThreatCategory.CONTACT_THREAT -> R.string.category_contact_threat
        ThreatCategory.SHAMING_OR_IMAGES -> R.string.category_shaming_or_images
        ThreatCategory.LEGAL_INTIMIDATION -> R.string.category_legal_intimidation
        ThreatCategory.PAYMENT_PRESSURE -> R.string.category_payment_pressure
        ThreatCategory.INTIMIDATION -> R.string.category_intimidation
    }

    @StringRes
    fun situationRes(s: Situation): Int = when (s) {
        Situation.PAID_FEE -> R.string.situation_paid_fee
        Situation.SHARED_SECRET -> R.string.situation_shared_secret
        Situation.INSTALLED_APP -> R.string.situation_installed_app
        Situation.THREATENED -> R.string.situation_threatened
        Situation.GAVE_PERMISSIONS -> R.string.situation_gave_permissions
    }

    @StringRes
    fun stepRes(id: String): Int? = when (id) {
        "STOP_PAYING" -> R.string.step_stop_paying
        "BANK" -> R.string.step_bank
        "REPORT" -> R.string.step_report
        "CHANGE_PIN" -> R.string.step_change_pin
        "NO_MORE_INSTALLS" -> R.string.step_no_more_installs
        "REMOVE_APP" -> R.string.step_remove_app
        "KEEP_MESSAGES" -> R.string.step_keep_messages
        "OFFICER" -> R.string.step_officer
        "TELE_MANAS" -> R.string.step_tele_manas
        "REMOVE_PERMISSIONS" -> R.string.step_remove_permissions
        "TELL_PEOPLE" -> R.string.step_tell_people
        else -> null
    }

    fun step(res: Resources, s: SafetyStep): String = stepRes(s.id)?.let { res.getString(it) } ?: s.text

    @StringRes
    fun saveResultRes(result: AddResult): Int = when (result) {
        AddResult.Saved -> R.string.save_saved
        AddResult.Duplicate -> R.string.save_duplicate
        AddResult.Unavailable -> R.string.ev_unavailable
        AddResult.Unreadable -> R.string.save_unreadable
        AddResult.ChainBroken -> R.string.save_chain_broken
        AddResult.WriteFailed -> R.string.save_write_failed
    }
}

@Composable
fun resources(): Resources = LocalResources.current
