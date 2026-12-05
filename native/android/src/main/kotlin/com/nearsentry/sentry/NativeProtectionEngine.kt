package com.nearsentry.sentry

enum class NativeProtectionState {
    DISARMED,
    ARMING,
    PROTECTED,
    GRACE,
    ALARM,
    DEGRADED,

    /** Radio loss while armed: the owner must authenticate in time or ALARM follows (ADR-0016). */
    CHALLENGE,

    /** Owner-declared, authenticated flight/sleep mode: link loss is intentionally not monitored. */
    FLIGHT,
}

enum class NativeEventType {
    ARM,
    DISARM,
    ANCHOR_PRESENT,
    ANCHOR_ABSENT,
    GRACE_EXPIRED,
    DEGRADED,
    RUNTIME_RECOVERED,
    AUTHENTICATED_DISMISSAL,
    SERVICE_RESTARTED,
    RADIO_OFF,
    RADIO_ON,
    CHALLENGE_CONFIRMED,
    CHALLENGE_EXPIRED,
    DECLARE_FLIGHT,
    REVALIDATION_EXPIRED,
    FLIGHT_EXPIRED,
}

data class NativeEngineEvent(
    val type: NativeEventType,
    val monotonicMs: Long,
    val detail: String = "",
)

data class NativeTransition(
    val previous: NativeProtectionState,
    val current: NativeProtectionState,
    val reason: String,
    val graceDeadlineMs: Long?,
    val accepted: Boolean,
)

class NativeProtectionEngine(
    private var graceMs: Long = 3_000,
    autoClearAlarm: Boolean = false,
) {
    var state: NativeProtectionState = NativeProtectionState.DISARMED
        private set

    /**
     * D-2 (ADR-0016). false (default): an alarm persists until authenticated dismissal even
     * if the trusted device returns. true: the returning anchor clears the alarm (0.0.0.1 behaviour).
     */
    var autoClearAlarm: Boolean = autoClearAlarm

    /**
     * True while ARMING is a re-validation of intended protection (after DEGRADED or FLIGHT),
     * as opposed to a fresh user arm. An absent anchor during re-validation must never silently
     * disarm: it is awaited and ends in ALARM (fail-secure).
     */
    var revalidating: Boolean = false
        private set

    var graceDeadlineMs: Long? = null
        private set

    fun setGraceMs(value: Long) {
        graceMs = value.coerceIn(1_000, 15_000)
    }

    fun restoreAsDegradedIfArmed(armedIntended: Boolean) {
        state = if (armedIntended) {
            NativeProtectionState.DEGRADED
        } else {
            NativeProtectionState.DISARMED
        }
        graceDeadlineMs = null
        revalidating = false
    }

    /** Process restart while the owner had declared flight mode: monitoring stays intentionally suspended. */
    fun restoreAsFlight() {
        state = NativeProtectionState.FLIGHT
        graceDeadlineMs = null
        revalidating = false
    }

    fun apply(event: NativeEngineEvent): NativeTransition {
        val previous = state
        var next = previous
        var accepted = true
        var reason = "ignored:${event.type.name.lowercase()}"

        when (previous) {
            NativeProtectionState.DISARMED -> when (event.type) {
                NativeEventType.ARM -> {
                    next = NativeProtectionState.ARMING
                    revalidating = false
                    reason = "arm_requested"
                }
                NativeEventType.DISARM -> reason = "already_disarmed"
                else -> accepted = false
            }

            NativeProtectionState.ARMING -> when (event.type) {
                NativeEventType.ANCHOR_PRESENT -> {
                    next = NativeProtectionState.PROTECTED
                    reason = "anchor_confirmed"
                }
                NativeEventType.ANCHOR_ABSENT ->
                    if (revalidating) {
                        // Fail-secure: never silently disarm intended protection. The
                        // re-validation window (coordinator) ends in ALARM if the anchor stays absent.
                        reason = "revalidation_awaiting_anchor"
                    } else {
                        next = NativeProtectionState.DISARMED
                        reason = "anchor_not_present_at_arm"
                    }
                NativeEventType.REVALIDATION_EXPIRED ->
                    if (revalidating) {
                        next = NativeProtectionState.ALARM
                        reason = "revalidation_expired_anchor_absent"
                    } else {
                        accepted = false
                    }
                NativeEventType.RADIO_OFF ->
                    if (revalidating) {
                        next = NativeProtectionState.CHALLENGE
                        reason = "radio_off_during_revalidation"
                    } else {
                        next = NativeProtectionState.DEGRADED
                        reason = "radio_off"
                    }
                NativeEventType.DISARM -> {
                    next = NativeProtectionState.DISARMED
                    reason = "disarm_requested"
                }
                NativeEventType.DEGRADED, NativeEventType.SERVICE_RESTARTED -> {
                    next = NativeProtectionState.DEGRADED
                    reason = event.detail.ifBlank { "runtime_degraded" }
                }
                else -> accepted = false
            }

            NativeProtectionState.PROTECTED -> when (event.type) {
                NativeEventType.ANCHOR_ABSENT -> {
                    next = NativeProtectionState.GRACE
                    graceDeadlineMs = event.monotonicMs + graceMs
                    reason = "anchor_lost"
                }
                NativeEventType.RADIO_OFF -> {
                    next = NativeProtectionState.CHALLENGE
                    reason = event.detail.ifBlank { "radio_off_verification_required" }
                }
                NativeEventType.DECLARE_FLIGHT -> {
                    next = NativeProtectionState.FLIGHT
                    reason = "flight_mode_declared"
                }
                NativeEventType.DISARM -> {
                    next = NativeProtectionState.DISARMED
                    reason = "disarm_requested"
                }
                NativeEventType.DEGRADED, NativeEventType.SERVICE_RESTARTED -> {
                    next = NativeProtectionState.DEGRADED
                    reason = event.detail.ifBlank { "runtime_degraded" }
                }
                NativeEventType.ANCHOR_PRESENT -> reason = "anchor_still_present"
                else -> accepted = false
            }

            NativeProtectionState.GRACE -> when (event.type) {
                NativeEventType.ANCHOR_PRESENT -> {
                    next = NativeProtectionState.PROTECTED
                    reason = "anchor_recovered"
                }
                NativeEventType.GRACE_EXPIRED -> {
                    val deadline = graceDeadlineMs
                    if (deadline != null && event.monotonicMs >= deadline) {
                        next = NativeProtectionState.ALARM
                        reason = "grace_expired"
                    } else {
                        reason = "grace_not_expired"
                    }
                }
                NativeEventType.ANCHOR_ABSENT -> reason = "anchor_still_absent"
                NativeEventType.RADIO_OFF -> {
                    next = NativeProtectionState.CHALLENGE
                    reason = event.detail.ifBlank { "radio_off_verification_required" }
                }
                NativeEventType.DISARM -> {
                    next = NativeProtectionState.DISARMED
                    reason = "disarm_requested"
                }
                // D-1 (ADR-0016): monitoring lost while the anchor is already absent is a
                // separation we can no longer observe. Fail secure instead of dropping the alarm.
                NativeEventType.DEGRADED, NativeEventType.SERVICE_RESTARTED -> {
                    next = NativeProtectionState.ALARM
                    reason = "degraded_while_anchor_absent:" +
                        event.detail.ifBlank { event.type.name.lowercase() }
                }
                else -> accepted = false
            }

            NativeProtectionState.CHALLENGE -> when (event.type) {
                NativeEventType.CHALLENGE_CONFIRMED -> {
                    next = NativeProtectionState.FLIGHT
                    reason = "challenge_confirmed_flight_mode"
                }
                NativeEventType.CHALLENGE_EXPIRED -> {
                    next = NativeProtectionState.ALARM
                    reason = "challenge_not_confirmed"
                }
                // The challenge deadline is fixed: a returning anchor ends it, nothing else extends it.
                NativeEventType.ANCHOR_PRESENT -> {
                    next = NativeProtectionState.PROTECTED
                    reason = "anchor_present_during_challenge"
                }
                else -> accepted = false
            }

            // Flight mode ends only by RADIO_ON (radio back after airplane mode, or the owner
            // ending it), by the maximum duration, or by disarm. A present anchor does NOT end it:
            // the owner may declare it while still connected, before switching airplane mode on.
            NativeProtectionState.FLIGHT -> when (event.type) {
                NativeEventType.RADIO_ON -> {
                    next = NativeProtectionState.ARMING
                    revalidating = true
                    reason = "flight_mode_exit_revalidating"
                }
                NativeEventType.FLIGHT_EXPIRED -> {
                    next = NativeProtectionState.CHALLENGE
                    reason = "flight_mode_max_duration"
                }
                NativeEventType.DISARM -> {
                    next = NativeProtectionState.DISARMED
                    reason = "disarm_requested"
                }
                else -> accepted = false
            }

            NativeProtectionState.ALARM -> when (event.type) {
                NativeEventType.AUTHENTICATED_DISMISSAL -> {
                    next = NativeProtectionState.DISARMED
                    reason = "alarm_authenticated_dismissal"
                }
                // D-2 (ADR-0016): by default only authentication dismisses a real alarm.
                NativeEventType.ANCHOR_PRESENT ->
                    if (autoClearAlarm) {
                        next = NativeProtectionState.PROTECTED
                        reason = "anchor_recovered_after_alarm"
                    } else {
                        accepted = false
                        reason = "alarm_persists_authentication_required"
                    }
                else -> accepted = false
            }

            NativeProtectionState.DEGRADED -> when (event.type) {
                NativeEventType.RUNTIME_RECOVERED, NativeEventType.SERVICE_RESTARTED -> {
                    next = NativeProtectionState.ARMING
                    revalidating = true
                    reason = "runtime_recovered_revalidation_required"
                }
                NativeEventType.DISARM -> {
                    next = NativeProtectionState.DISARMED
                    reason = "disarm_requested"
                }
                NativeEventType.DEGRADED -> reason = event.detail.ifBlank { "runtime_degraded" }
                else -> accepted = false
            }
        }

        if (next != NativeProtectionState.ARMING) {
            revalidating = false
        }

        if (next != NativeProtectionState.GRACE) {
            graceDeadlineMs = null
        }
        state = next
        return NativeTransition(
            previous = previous,
            current = next,
            reason = reason,
            graceDeadlineMs = graceDeadlineMs,
            accepted = accepted,
        )
    }
}
