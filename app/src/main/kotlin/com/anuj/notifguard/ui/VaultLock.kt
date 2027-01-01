package com.anuj.notifguard.ui

import android.app.KeyguardManager
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Guards everything about the private contact. */
interface VaultLock {
    val unlocked: StateFlow<Boolean>

    /** False when the phone has no screen lock to ask for. */
    fun available(): Boolean
    fun unlock(onError: (String) -> Unit)
    fun lock()
}

/** Fingerprint, face or the phone's PIN. Locks again as soon as the app leaves the screen. */
class BiometricVaultLock(private val activity: FragmentActivity) : VaultLock {
    private val state = MutableStateFlow(false)
    override val unlocked = state.asStateFlow()
    private val allowed = BIOMETRIC_WEAK or DEVICE_CREDENTIAL

    init {
        activity.lifecycle.addObserver(LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) lock()
        })
    }

    override fun available(): Boolean =
        activity.getSystemService(KeyguardManager::class.java).isDeviceSecure ||
            BiometricManager.from(activity).canAuthenticate(allowed) == BiometricManager.BIOMETRIC_SUCCESS

    override fun unlock(onError: (String) -> Unit) {
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                state.value = true
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                val cancelled = errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                    errorCode == BiometricPrompt.ERROR_CANCELED || errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON
                if (!cancelled) onError(errString.toString())
            }
        }
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock")
            .setSubtitle("Private messages")
            .setAllowedAuthenticators(allowed)
            .build()
        BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback).authenticate(info)
    }

    override fun lock() {
        state.value = false
    }
}
