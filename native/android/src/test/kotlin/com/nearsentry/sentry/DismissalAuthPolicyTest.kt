package com.nearsentry.sentry

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DismissalAuthPolicyTest {
    /** Regression F-03: STRONG|CREDENTIAL is rejected by AndroidX on API 28 and 29. */
    @Test
    fun api28And29AvoidTheUnsupportedCombination() {
        for (sdk in listOf(28, 29)) {
            val candidates = DismissalAuthPolicy.candidates(sdk)
            assertEquals("sdk $sdk", listOf(BIOMETRIC_WEAK or DEVICE_CREDENTIAL), candidates)
            assertTrue(candidates.none { it == (BIOMETRIC_STRONG or DEVICE_CREDENTIAL) })
        }
    }

    @Test
    fun otherLevelsRequireStrongBiometricOrDeviceCredential() {
        for (sdk in listOf(26, 27, 30, 33, 34, 35)) {
            assertEquals(
                "sdk $sdk",
                listOf(BIOMETRIC_STRONG or DEVICE_CREDENTIAL),
                DismissalAuthPolicy.candidates(sdk),
            )
        }
    }

    @Test
    fun unavailableReasonsAreActionableAndDistinct() {
        val codes = listOf(
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED,
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE,
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE,
            BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED,
            BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED,
        )
        val messages = codes.map { DismissalAuthPolicy.describeUnavailable(it) }
        assertEquals("only the missing screen lock has its own instruction", R.string.ns_auth_none_enrolled, messages.first())
        assertEquals(setOf(R.string.ns_auth_unavailable), messages.drop(1).toSet())
    }
}
