package com.nearsentry.sentry

import androidx.annotation.StringRes

/**
 * 0.1.0.17 - one place that says which action needs the owner's fingerprint/PIN.
 *
 * Principle (ADR-0017): anything that makes protection EASIER to defeat, or that proves the owner is
 * present after a security event, needs authentication; anything that only adds protection does not.
 * No biometric material is ever stored or inspected: Android's BiometricPrompt returns success/failure.
 */
enum class AuthAction(@StringRes val title: Int, @StringRes val subtitle: Int) {
    DISMISS_ALARM(R.string.ns_ask_dismiss, R.string.ns_ask_dismiss_about),
    CONFIRM_CHALLENGE(R.string.ns_ask_challenge, R.string.ns_ask_flight_about),
    DECLARE_FLIGHT(R.string.ns_ask_flight, R.string.ns_ask_flight_about),
    DISARM(R.string.ns_ask_disarm, R.string.ns_ask_disarm_about),
    WEAKEN_SETTINGS(R.string.ns_ask_weaken, R.string.ns_ask_weaken_about),
    CHANGE_ANCHOR(R.string.ns_ask_anchor, R.string.ns_ask_anchor_about),
    LEAVE_MAXIMUM(R.string.ns_ask_leave, R.string.ns_ask_weaken_about),
    CHANGE_AUTOMATION(R.string.ns_ask_automation, R.string.ns_ask_automation_about),
    EXPORT_BACKUP(R.string.ns_ask_export, R.string.ns_ask_export_about),
    IMPORT_BACKUP(R.string.ns_ask_import, R.string.ns_ask_import_about),
    DELETE_DATA(R.string.ns_ask_delete, R.string.ns_ask_delete_about),
    PAIR_WATCH(R.string.ns_ask_pair, R.string.ns_ask_pair_about),
    UNPAIR_WATCH(R.string.ns_ask_unpair, R.string.ns_ask_unpair_about),
    EXPORT_JOURNAL(R.string.ns_ask_journal, R.string.ns_ask_journal_about),
    ENABLE_PHONE_LOCK(R.string.ns_ask_lock, R.string.ns_ask_lock_about),
}

enum class AuthRequirement { NONE, STRONG }

object AuthorizationMatrix {
    /** The single source of truth, also rendered into docs/02-specifications/AUTHORIZATION_MATRIX.md. */
    val requirements: Map<String, AuthRequirement> = linkedMapOf(
        "arm" to AuthRequirement.NONE,
        "disarm" to AuthRequirement.STRONG,
        "dismissAlarm" to AuthRequirement.STRONG,
        "confirmChallenge" to AuthRequirement.STRONG,
        "declareFlightMode" to AuthRequirement.STRONG,
        "endFlightMode" to AuthRequirement.NONE,
        "settings.strengthen" to AuthRequirement.NONE,
        "settings.weaken" to AuthRequirement.STRONG,
        "anchor.enrollFirst" to AuthRequirement.NONE,
        "anchor.replace" to AuthRequirement.STRONG,
        "profile.select" to AuthRequirement.NONE,
        "profile.leaveMaximum" to AuthRequirement.STRONG,
        "automation.change" to AuthRequirement.STRONG,
        "backup.export" to AuthRequirement.STRONG,
        "backup.import" to AuthRequirement.STRONG,
        "data.delete" to AuthRequirement.STRONG,
        "phoneLock.change" to AuthRequirement.STRONG,
        "find.phoneRequest" to AuthRequirement.NONE,
        "find.watchRequest" to AuthRequirement.NONE,
        "features.weaken" to AuthRequirement.STRONG,
        "features.strengthen" to AuthRequirement.NONE,
        "link.pair" to AuthRequirement.STRONG,
        "link.unpair" to AuthRequirement.STRONG,
        "journal.export" to AuthRequirement.STRONG,
        "incident.delete" to AuthRequirement.STRONG,
        "incident.label" to AuthRequirement.NONE,
    )
}

/**
 * Single-use, short-lived authorization tickets. A ticket is created BEFORE the prompt and consumed
 * when it succeeds, so a stale result (activity recreated, prompt superseded, replayed callback) can
 * never run an action. Only one prompt can be in flight.
 */
class AuthSession(private val clock: MonotonicClock, private val ttlMs: Long = 60_000) {
    class Ticket internal constructor(val id: Long, val action: AuthAction, internal val expiresAtMs: Long)

    private var next = 1L
    private var active: Ticket? = null

    /** Returns null when another prompt is still in flight and valid. */
    fun begin(action: AuthAction): Ticket? {
        val current = active
        if (current != null && clock.elapsedMs() < current.expiresAtMs) return null
        val ticket = Ticket(next++, action, clock.elapsedMs() + ttlMs)
        active = ticket
        return ticket
    }

    /** True exactly once per ticket, only while it is the active, unexpired one. */
    fun complete(ticket: Ticket): Boolean {
        val current = active ?: return false
        if (current.id != ticket.id || clock.elapsedMs() >= current.expiresAtMs) return false
        active = null
        return true
    }

    /** Cancelled, failed or abandoned prompt. */
    fun abort(ticket: Ticket) {
        if (active?.id == ticket.id) active = null
    }
}
