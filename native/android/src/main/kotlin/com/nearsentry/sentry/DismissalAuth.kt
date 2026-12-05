package com.nearsentry.sentry

import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/**
 * Which authenticator combinations may dismiss an alarm on a given API level.
 *
 * `BIOMETRIC_STRONG or DEVICE_CREDENTIAL` is rejected by AndroidX Biometric on
 * API 28 and 29 (`isSupportedCombination`), which would make the alarm
 * undismissable there. On those two levels the weakest accepted combination is
 * `BIOMETRIC_WEAK or DEVICE_CREDENTIAL`. See ADR-0012.
 */
object DismissalAuthPolicy {
    fun candidates(sdkInt: Int): List<Int> =
        if (sdkInt == Build.VERSION_CODES.P || sdkInt == Build.VERSION_CODES.Q) {
            listOf(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
        } else {
            listOf(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)
        }

    fun describeUnavailable(biometricManagerCode: Int): String = when (biometricManagerCode) {
        BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ->
            "No screen lock or biometric is set up. Set a screen lock in Android settings; " +
                "until then the alarm can only stop when the trusted device returns."
        BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE ->
            "This device has no supported authentication hardware."
        BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE ->
            "Authentication hardware is temporarily unavailable. Try again."
        BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED ->
            "A security update is required before authentication can be used."
        else -> "Authentication is unavailable on this device (code $biometricManagerCode)."
    }
}

sealed interface DismissalOutcome {
    data object Success : DismissalOutcome
    data object Cancelled : DismissalOutcome
    data class Failed(val message: String) : DismissalOutcome
    data class Unavailable(val message: String) : DismissalOutcome
}

/**
 * Runs the authentication prompt that gates alarm dismissal. Every path ends in
 * exactly one [DismissalOutcome]; only [DismissalOutcome.Success] may dismiss.
 */
class DismissalAuthenticator(
    private val activity: FragmentActivity,
    private val title: String = "Dismiss NearSentry alarm",
    private val subtitle: String = "Confirm that the phone is back under your control",
) {
    fun authenticate(onOutcome: (DismissalOutcome) -> Unit) {
        val manager = BiometricManager.from(activity)
        var lastCode = BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED
        val authenticators = DismissalAuthPolicy.candidates(Build.VERSION.SDK_INT).firstOrNull {
            lastCode = manager.canAuthenticate(it)
            lastCode == BiometricManager.BIOMETRIC_SUCCESS
        }
        if (authenticators == null) {
            onOutcome(DismissalOutcome.Unavailable(DismissalAuthPolicy.describeUnavailable(lastCode)))
            return
        }

        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onOutcome(DismissalOutcome.Success)
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                val cancelled = errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                    errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                    errorCode == BiometricPrompt.ERROR_CANCELED
                onOutcome(
                    if (cancelled) DismissalOutcome.Cancelled
                    else DismissalOutcome.Failed(errString.toString()),
                )
            }
        }

        try {
            BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback)
                .authenticate(
                    BiometricPrompt.PromptInfo.Builder()
                        .setTitle(title)
                        .setSubtitle(subtitle)
                        .setAllowedAuthenticators(authenticators)
                        .build(),
                )
        } catch (error: IllegalArgumentException) {
            onOutcome(DismissalOutcome.Unavailable("Authentication prompt rejected: ${error.message}"))
        } catch (error: IllegalStateException) {
            onOutcome(DismissalOutcome.Failed("Authentication prompt could not be shown: ${error.message}"))
        }
    }
}
