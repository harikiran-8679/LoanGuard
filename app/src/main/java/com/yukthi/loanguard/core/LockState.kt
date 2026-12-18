package com.yukthi.loanguard.core

/** Screen lock in front of the Evidence tab. It protects the screen only, not the stored file. */
data class LockState(
    val hasAuthenticator: Boolean = false,
    val requireUnlock: Boolean = true,
    val unlocked: Boolean = false
) {
    /** A phone with no screen lock must not lock its owner out of their own evidence. */
    val contentVisible: Boolean get() = !hasAuthenticator || !requireUnlock || unlocked

    fun authenticated(): LockState = copy(unlocked = true)

    /** The app went to the background, or the user left the Evidence tab. */
    fun left(): LockState = copy(unlocked = false)

    fun availability(available: Boolean): LockState =
        if (available == hasAuthenticator) this else copy(hasAuthenticator = available, unlocked = false)

    /** The setting can only be changed while the content is already open. */
    fun requireUnlock(required: Boolean): LockState =
        if (!contentVisible) this else copy(requireUnlock = required, unlocked = true)
}
