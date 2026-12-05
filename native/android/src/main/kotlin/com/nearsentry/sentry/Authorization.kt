package com.nearsentry.sentry

/**
 * 0.1.0.17 - one place that says which action needs the owner's fingerprint/PIN.
 *
 * Principle (ADR-0017): anything that makes protection EASIER to defeat, or that proves the owner is
 * present after a security event, needs authentication; anything that only adds protection does not.
 * No biometric material is ever stored or inspected: Android's BiometricPrompt returns success/failure.
 */
enum class AuthAction(val title: String, val subtitle: String) {
    DISMISS_ALARM("Dismiss alarm", "Authenticate to stop the alarm and switch protection off"),
    CONFIRM_CHALLENGE("Confirm it is you", "NearSentry will switch to flight mode (separation is not monitored)"),
    DECLARE_FLIGHT("Declare flight / sleep mode", "NearSentry will NOT monitor separation until you end it"),
    DISARM("Switch protection off", "Authenticate to switch NearSentry protection off"),
    WEAKEN_SETTINGS("Reduce protection", "This change makes protection easier to defeat"),
    CHANGE_ANCHOR("Change trusted device", "Authenticate to replace the trusted watch"),
    LEAVE_MAXIMUM("Leave maximum protection", "Authenticate to leave the locked profile"),
    CHANGE_AUTOMATION("Change automatic profiles", "Automatic profiles can select weaker protection"),
    EXPORT_BACKUP("Export configuration", "Authenticate to export an encrypted configuration backup"),
    IMPORT_BACKUP("Restore configuration", "Authenticate to restore a configuration backup"),
    DELETE_DATA("Delete stored data", "Authenticate to delete incident and journal data"),
    ENABLE_PHONE_LOCK("Phone lock on theft event", "Authenticate to change the phone lock setting"),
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
        "transport.off" to AuthRequirement.STRONG,
        "transport.enable" to AuthRequirement.NONE,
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
