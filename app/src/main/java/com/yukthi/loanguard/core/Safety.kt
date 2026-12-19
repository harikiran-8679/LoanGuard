package com.yukthi.loanguard.core

/** What the user says happened. Nothing about it is stored. */
enum class Situation(val label: String) {
    PAID_FEE("I paid a fee"),
    SHARED_SECRET("I shared an OTP or PIN"),
    INSTALLED_APP("I installed an APK or loan app"),
    THREATENED("I am getting threats"),
    GAVE_PERMISSIONS("I gave app permissions")
}

enum class StepLink { NONE, APP_SETTINGS, EVIDENCE }

/** [id] names the step for translation; [text] is the English wording. */
data class SafetyStep(val text: String, val link: StepLink = StepLink.NONE, val id: String = "")

/** The only phone numbers and website this app may show as help. */
val VERIFIED_CONTACTS = listOf("1930", "cybercrime.gov.in", "14416")

private const val REPORT_TEXT = "Report it: National Cyber Crime Helpline 1930, or cybercrime.gov.in."
private const val OFFICER_TEXT = "You can contact the lender's Grievance Redressal Officer."
private const val BANK_TEXT =
    "Call your bank on the number printed on your card or on its official site, and ask it to block the card or transaction."

private val REPORT = SafetyStep(REPORT_TEXT, id = "REPORT")
private val OFFICER = SafetyStep(OFFICER_TEXT, id = "OFFICER")
private val BANK = SafetyStep(BANK_TEXT, id = "BANK")

fun safetySteps(situation: Situation): List<SafetyStep> = when (situation) {
    Situation.PAID_FEE -> listOf(
        SafetyStep("Stop paying. Do not send more money, even if they say it will release the loan or return the fee.", id = "STOP_PAYING"),
        BANK,
        REPORT
    )
    Situation.SHARED_SECRET -> listOf(
        BANK,
        SafetyStep("Change your banking PIN and passwords using your bank's official app or site.", id = "CHANGE_PIN"),
        REPORT
    )
    Situation.INSTALLED_APP -> listOf(
        SafetyStep("Do not install anything else they send.", id = "NO_MORE_INSTALLS"),
        SafetyStep("Remove the app in your phone's Settings, under Apps.", StepLink.APP_SETTINGS, id = "REMOVE_APP"),
        REPORT
    )
    Situation.THREATENED -> listOf(
        SafetyStep("Keep the messages. Save them as evidence and export a PDF.", StepLink.EVIDENCE, id = "KEEP_MESSAGES"),
        REPORT,
        OFFICER,
        SafetyStep("If you feel distressed, call Tele-MANAS 14416. It is free and open 24x7.", id = "TELE_MANAS")
    )
    Situation.GAVE_PERMISSIONS -> listOf(
        SafetyStep("In your phone's Settings, under Apps, remove the app's permissions or the app itself.", StepLink.APP_SETTINGS, id = "REMOVE_PERMISSIONS"),
        SafetyStep("Tell people close to you not to pay or reply if someone contacts them about you.", id = "TELL_PEOPLE"),
        REPORT
    )
}

/** Steps for everything ticked, in a fixed order, each shown once. */
fun safetySteps(selected: Set<Situation>): List<SafetyStep> =
    Situation.entries.filter { it in selected }.flatMap { safetySteps(it) }.distinct()
