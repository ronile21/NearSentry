package com.nearsentry.sentry

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.FragmentActivity

/**
 * "Is it you?" screen (ADR-0016). Shown over the lock screen when Bluetooth or airplane mode
 * is switched on while protection is armed. Only a successful fingerprint/PIN confirms flight
 * mode; doing nothing lets the deadline run out and the alarm sounds.
 */
class ChallengeActivity : FragmentActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var countdown: TextView
    private lateinit var status: TextView
    private val words by lazy { NativeText.context(this) }
    private lateinit var button: Button

    private val ticker = object : Runnable {
        override fun run() {
            val runtime = SentryRuntime.get(applicationContext)
            if (runtime.state() != NativeProtectionState.CHALLENGE) {
                finish()
                return
            }
            val remainingMs = runtime.snapshot()["challengeRemainingMs"] as? Number
            countdown.text = words.getString(
                R.string.ns_screen_challenge_countdown, ((remainingMs?.toLong() ?: 0L) / 1000) + 1,
            )
            handler.postDelayed(this, TICK_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showOverLockScreen()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
            setBackgroundColor(Color.rgb(150, 70, 0))
        }
        root.addView(TextView(this).apply {
            text = words.getString(R.string.ns_screen_challenge)
            textSize = 32f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        })
        root.addView(TextView(this).apply {
            text = words.getString(R.string.ns_screen_challenge_text)
            textSize = 18f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 30, 0, 20)
        })
        countdown = TextView(this).apply {
            textSize = 24f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 30)
        }
        root.addView(countdown)
        button = Button(this).apply {
            text = words.getString(R.string.ns_screen_challenge_button)
            setOnClickListener { authenticate() }
        }
        root.addView(button)
        status = TextView(this).apply {
            textSize = 16f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 30, 0, 0)
            contentDescription = words.getString(R.string.ns_auth_status)
        }
        root.addView(status)
        setContentView(
            root,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
    }

    override fun onResume() {
        super.onResume()
        handler.post(ticker)
    }

    override fun onPause() {
        handler.removeCallbacks(ticker)
        super.onPause()
    }

    private fun showOverLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD,
            )
        }
    }

    private fun authenticate() {
        button.isEnabled = false
        status.text = ""
        DismissalAuthenticator(this, AuthAction.CONFIRM_CHALLENGE).authenticate { outcome ->
            button.isEnabled = true
            when (outcome) {
                DismissalOutcome.Success -> {
                    SentryRuntime.get(applicationContext).confirmChallenge()
                    finish()
                }
                DismissalOutcome.Cancelled -> status.text = words.getString(R.string.ns_auth_cancelled)
                is DismissalOutcome.Failed -> status.text = words.getString(R.string.ns_auth_failed, outcome.message)
                is DismissalOutcome.Unavailable -> status.text = outcome.message
            }
        }
    }

    private companion object {
        const val TICK_MS = 500L
    }
}
