package com.mediasaver.security

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat

/**
 * Zero-dependency on-device authentication helper supporting Android BiometricPrompt (API 28+)
 * and KeyguardManager device credential fallback (API 26–27).
 */
interface AppLockAuthenticator {
    fun canAuthenticate(context: Context): Boolean
    fun authenticate(
        activity: Activity,
        title: String,
        subtitle: String,
        negativeButtonText: String,
        onLaunchLegacyCredential: (Intent) -> Unit,
        onSuccess: () -> Unit,
        onError: (String?) -> Unit
    )
}

object PlatformAppLockAuthenticator : AppLockAuthenticator {

    override fun canAuthenticate(context: Context): Boolean {
        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val isDeviceSecure = keyguard?.isDeviceSecure == true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bioManager = context.getSystemService(BiometricManager::class.java)
            val result = bioManager?.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            return result == BiometricManager.BIOMETRIC_SUCCESS || isDeviceSecure
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val bioManager = context.getSystemService(BiometricManager::class.java)
            @Suppress("DEPRECATION")
            val result = bioManager?.canAuthenticate()
            return result == BiometricManager.BIOMETRIC_SUCCESS || isDeviceSecure
        }
        return isDeviceSecure
    }

    override fun authenticate(
        activity: Activity,
        title: String,
        subtitle: String,
        negativeButtonText: String,
        onLaunchLegacyCredential: (Intent) -> Unit,
        onSuccess: () -> Unit,
        onError: (String?) -> Unit
    ) {
        if (!canAuthenticate(activity)) {
            onError(null)
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val builder = BiometricPrompt.Builder(activity)
                .setTitle(title)
                .setSubtitle(subtitle)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                builder.setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                @Suppress("DEPRECATION")
                builder.setDeviceCredentialAllowed(true)
            } else {
                // API 28 does not support setDeviceCredentialAllowed on BiometricPrompt.
                val keyguard = activity.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
                @Suppress("DEPRECATION")
                val credentialIntent = keyguard?.createConfirmDeviceCredentialIntent(title, subtitle)
                if (credentialIntent != null) {
                    onLaunchLegacyCredential(credentialIntent)
                    return
                }
                builder.setNegativeButton(
                    negativeButtonText,
                    ContextCompat.getMainExecutor(activity)
                ) { _, _ -> onError(null) }
            }

            val callback = object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                    onError(errString?.toString())
                }

                override fun onAuthenticationFailed() {
                    // System UI keeps the prompt open for retries.
                }
            }

            runCatching {
                builder.build().authenticate(
                    CancellationSignal(),
                    ContextCompat.getMainExecutor(activity),
                    callback
                )
            }.onFailure { err ->
                onError(err.localizedMessage)
            }
            return
        }

        val keyguard = activity.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        @Suppress("DEPRECATION")
        val credentialIntent = keyguard?.createConfirmDeviceCredentialIntent(title, subtitle)
        if (credentialIntent != null) {
            onLaunchLegacyCredential(credentialIntent)
        } else {
            onError(null)
        }
    }
}
