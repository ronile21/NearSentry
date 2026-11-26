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

class AlarmActivity : FragmentActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var status: TextView
    private lateinit var button: Button

    private val stateWatcher = object : Runnable {
        override fun run() {
            // The alarm also ends when the trusted device returns; never leave a
            // stale red screen behind.
            if (SentryRuntime.get(applicationContext).state() != NativeProtectionState.ALARM) {
                finish()
                return
            }
            handler.postDelayed(this, STATE_POLL_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showOverLockScreen()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
            setBackgroundColor(Color.rgb(120, 0, 0))
        }

        root.addView(TextView(this).apply {
            text = "NEARSENTRY ALARM"
            textSize = 32f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        })
        root.addView(TextView(this).apply {
            text = "Your trusted Garmin device is no longer nearby."
            textSize = 18f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 30, 0, 40)
        })
        button = Button(this).apply {
            text = "Authenticate to dismiss"
            setOnClickListener { authenticate() }
        }
        root.addView(button)
        status = TextView(this).apply {
            textSize = 16f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 30, 0, 0)
            contentDescription = "Authentication status"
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
        handler.post(stateWatcher)
    }

    override fun onPause() {
        handler.removeCallbacks(stateWatcher)
        super.onPause()
    }

    /** `setShowWhenLocked`/`setTurnScreenOn` exist from API 27; minSdk is 26. */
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
        DismissalAuthenticator(this).authenticate { outcome ->
            button.isEnabled = true
            when (outcome) {
                DismissalOutcome.Success -> {
                    SentryRuntime.get(applicationContext).authenticatedDismissal()
                    finish()
                }
                DismissalOutcome.Cancelled -> status.text = "Authentication cancelled."
                is DismissalOutcome.Failed -> status.text = "Authentication failed: ${outcome.message}"
                is DismissalOutcome.Unavailable -> status.text = outcome.message
            }
        }
    }

    private companion object {
        const val STATE_POLL_MS = 1_000L
    }
}
