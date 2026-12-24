package com.nearsentry.sentry

import android.content.Context
import android.hardware.biometrics.BiometricManager as FrameworkBiometricManager
import androidx.fragment.app.FragmentActivity
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowBiometricManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DismissalAuthenticatorTest {
    /**
     * Failure path: when no authenticator is usable the alarm must stay active and the
     * user must be told why. The outcome must never be Success. (The prompt-success
     * and prompt-cancel callbacks need a real BiometricPrompt and are covered by the
     * hardware validation plan, HV-AUTH-*.)
     */
    @Test
    fun unavailableAuthenticationNeverSucceedsAndExplainsWhy() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val framework = context.getSystemService(FrameworkBiometricManager::class.java)
        Shadow.extract<ShadowBiometricManager>(framework).setCanAuthenticate(false)

        val activity = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
        val outcomes = mutableListOf<DismissalOutcome>()
        DismissalAuthenticator(activity, AuthAction.DISMISS_ALARM).authenticate { outcomes += it }

        assertEquals("exactly one outcome expected", 1, outcomes.size)
        val outcome = outcomes.single()
        assertTrue("got $outcome", outcome is DismissalOutcome.Unavailable)
        assertTrue((outcome as DismissalOutcome.Unavailable).message.isNotBlank())
    }
}
