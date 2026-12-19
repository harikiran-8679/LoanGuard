package com.yukthi.loanguard.core

/**
 * Day 9: what the Threat Shield status line says. Display only; it decides nothing about detection.
 * Notifications are read only from apps the user chose, so access alone is never ACTIVE.
 */
enum class ShieldState { OFF, CONNECTING, NOT_CONNECTED, NO_APPS, ACTIVE }

object ShieldStatus {
    /** How long "granted but not connected" may show as connecting before it says not connected. */
    const val GRACE_MILLIS = 8_000L

    /**
     * @param accessGranted the system lists this app as an enabled notification listener
     * @param listenerConnected the listener service is connected right now
     * @param chosenApps how many apps the user chose to watch
     * @param waitedLong granted-but-not-connected has lasted [GRACE_MILLIS] without a change
     */
    fun of(accessGranted: Boolean, listenerConnected: Boolean, chosenApps: Int, waitedLong: Boolean): ShieldState = when {
        !accessGranted -> ShieldState.OFF
        !listenerConnected -> if (waitedLong) ShieldState.NOT_CONNECTED else ShieldState.CONNECTING
        chosenApps <= 0 -> ShieldState.NO_APPS
        else -> ShieldState.ACTIVE
    }
}
