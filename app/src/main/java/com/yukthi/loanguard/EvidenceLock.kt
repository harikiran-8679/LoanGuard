package com.yukthi.loanguard

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import com.yukthi.loanguard.core.LockState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Process-wide lock state, so rotating the screen does not lock again. A new process starts locked. */
object EvidenceLock {
    private const val PREFS = "lock"
    private const val REQUIRE = "require_unlock"

    private val mutable = MutableStateFlow(LockState())
    val state: StateFlow<LockState> = mutable.asStateFlow()

    /** Call on entering the screen and on every resume: the user may have added or removed a screen lock. */
    fun refresh(context: Context) {
        val required = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(REQUIRE, true)
        mutable.value = mutable.value.copy(requireUnlock = required).availability(authenticators(context) != null)
    }

    fun authenticated() {
        mutable.value = mutable.value.authenticated()
    }

    fun lock() {
        mutable.value = mutable.value.left()
    }

    fun setRequireUnlock(context: Context, required: Boolean) {
        val next = mutable.value.requireUnlock(required)
        mutable.value = next
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(REQUIRE, next.requireUnlock).apply()
    }

    /**
     * The authenticator set to ask for, or null when the phone has no screen lock and no usable biometric.
     * BIOMETRIC_WEAK with DEVICE_CREDENTIAL is allowed on every API level. DEVICE_CREDENTIAL alone needs API 30,
     * and BIOMETRIC_STRONG with DEVICE_CREDENTIAL does not work on API 28-29.
     */
    fun authenticators(context: Context): Int? {
        val manager = BiometricManager.from(context)
        val choices = buildList {
            add(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
            if (Build.VERSION.SDK_INT >= 30) add(DEVICE_CREDENTIAL)
        }
        choices.firstOrNull { manager.canAuthenticate(it) == BiometricManager.BIOMETRIC_SUCCESS }
            ?.let { return it }
        // Stay locked if there is a screen lock but the library cannot tell; the prompt will say what is wrong.
        val secure = context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true
        return if (secure) BIOMETRIC_WEAK or DEVICE_CREDENTIAL else null
    }
}
