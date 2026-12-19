package com.yukthi.loanguard.core

/**
 * Day 9: whether the first-run guide is shown. Pure logic; the Android side gathers the signals and stores the flags.
 *
 * Order of precedence:
 * 1. done: never show again on its own (the user can still open the guide from the menu).
 * 2. in progress: the guide was started on this install and not finished. Show it, even though the guide itself may
 *    have created a language choice or turned on notification access. Those must not look like an existing user.
 * 3. any sign of an existing user: skip and mark done. Existing users are never forced through setup.
 * 4. otherwise: a new user. Show it.
 */
enum class OnboardingDecision { SHOW, SKIP, SKIP_AND_MARK_DONE }

/** Signs that this install was in use before the guide existed. Each is checked for existence only. */
data class ExistingUserSignals(
    val updatedInPlace: Boolean = false,
    val languageSaved: Boolean = false,
    val watchedAppsChosen: Boolean = false,
    val evidenceDataExists: Boolean = false,
    val notificationAccessGranted: Boolean = false,
    val protectionTicksExist: Boolean = false
) {
    val any: Boolean
        get() = updatedInPlace || languageSaved || watchedAppsChosen || evidenceDataExists ||
            notificationAccessGranted || protectionTicksExist
}

object OnboardingGate {
    fun decide(doneFlag: Boolean, inProgress: Boolean, signals: ExistingUserSignals): OnboardingDecision = when {
        doneFlag -> OnboardingDecision.SKIP
        inProgress -> OnboardingDecision.SHOW
        signals.any -> OnboardingDecision.SKIP_AND_MARK_DONE
        else -> OnboardingDecision.SHOW
    }
}

/** Where the two flags live. Android uses the "onboarding" preferences file; tests use memory. */
interface OnboardingFlags {
    var done: Boolean
    var inProgress: Boolean
}

/**
 * The flag changes around the guide, kept here so they can be tested without a phone.
 * Every write happens before the change it protects: [start] marks the guide in progress before the user can pick a
 * language or open Settings, and [beforeSetupChange] repeats it before each such change.
 */
class OnboardingFlow(private val flags: OnboardingFlags) {
    /** True when the first-run guide should be shown now. Records the outcome before returning. */
    fun start(signals: ExistingUserSignals): Boolean =
        when (OnboardingGate.decide(flags.done, flags.inProgress, signals)) {
            OnboardingDecision.SKIP -> false
            OnboardingDecision.SKIP_AND_MARK_DONE -> {
                flags.done = true
                false
            }
            OnboardingDecision.SHOW -> {
                flags.inProgress = true
                true
            }
        }

    /** Before the first-run guide saves a language or sends the user to notification settings. */
    fun beforeSetupChange(firstRun: Boolean) {
        if (firstRun && !flags.done) flags.inProgress = true
    }

    /** "Start using LoanGuard" on the first-run guide. */
    fun finish() {
        flags.done = true
        flags.inProgress = false
    }

    // Reopening the guide from the menu ("Setup guide") calls none of these: it changes no flag, so an existing user
    // never becomes a first-time user again.
}
