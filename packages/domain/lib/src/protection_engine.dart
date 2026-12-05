import 'protection_event.dart';
import 'protection_policy.dart';
import 'protection_state.dart';
import 'transition_result.dart';

final class ProtectionEngine {
  ProtectionEngine({
    ProtectionPolicy policy = const ProtectionPolicy(),
    ProtectionState initialState = ProtectionState.disarmed,
  })  : _policy = policy,
        _state = initialState;

  ProtectionPolicy _policy;
  ProtectionState _state;
  int? _graceDeadlineMicros;
  bool _revalidating = false;

  ProtectionState get state => _state;
  ProtectionPolicy get policy => _policy;
  int? get graceDeadlineMicros => _graceDeadlineMicros;

  /// True while ARMING is a re-validation of intended protection (after DEGRADED or FLIGHT),
  /// as opposed to a fresh user arm. An absent anchor during re-validation never silently disarms.
  bool get revalidating => _revalidating;

  void updatePolicy(ProtectionPolicy policy) {
    _policy = policy;
  }

  TransitionResult apply(ProtectionEvent event) {
    final previous = _state;
    var next = previous;
    var reason = 'ignored:${event.runtimeType}';
    var accepted = true;

    bool isDegradation(ProtectionEvent e) =>
        e is RuntimeDegraded ||
        e is PermissionLost ||
        e is BluetoothDisabled ||
        e is ServiceRestarted;

    switch (previous) {
      case ProtectionState.disarmed:
        if (event is ArmRequested) {
          next = ProtectionState.arming;
          _revalidating = false;
          reason = 'arm_requested';
        } else if (event is DisarmRequested) {
          reason = 'already_disarmed';
        } else {
          accepted = false;
        }
        break;

      case ProtectionState.arming:
        if (event is PrerequisitesValidated) {
          next = event.anchorPresent
              ? ProtectionState.protected
              : ProtectionState.disarmed;
          reason = event.anchorPresent
              ? 'prerequisites_validated'
              : 'anchor_not_present';
        } else if (event is AnchorConfirmed) {
          next = ProtectionState.protected;
          reason = 'anchor_confirmed';
        } else if (event is DisarmRequested) {
          next = ProtectionState.disarmed;
          reason = 'disarm_requested';
        } else if (event is AnchorLost) {
          if (_revalidating) {
            // Fail-secure: never silently disarm intended protection; the re-validation
            // window ends in ALARM when the anchor stays absent.
            reason = 'revalidation_awaiting_anchor';
          } else {
            next = ProtectionState.disarmed;
            reason = 'anchor_not_present_at_arm';
          }
        } else if (event is RevalidationExpired) {
          if (_revalidating) {
            next = ProtectionState.alarm;
            reason = 'revalidation_expired_anchor_absent';
          } else {
            accepted = false;
          }
        } else if (event is RadioOff) {
          if (_revalidating) {
            next = ProtectionState.challenge;
            reason = 'radio_off_during_revalidation';
          } else {
            next = ProtectionState.degraded;
            reason = 'radio_off';
          }
        } else if (isDegradation(event)) {
          next = ProtectionState.degraded;
          reason = _degradedReason(event);
        } else {
          accepted = false;
        }
        break;

      case ProtectionState.protected:
        if (event is AnchorLost) {
          next = ProtectionState.grace;
          _graceDeadlineMicros =
              event.monotonicMicros + _policy.gracePeriod.inMicroseconds;
          reason = 'anchor_lost';
        } else if (event is RadioOff) {
          next = ProtectionState.challenge;
          reason = 'radio_off_verification_required';
        } else if (event is FlightDeclared) {
          next = ProtectionState.flight;
          reason = 'flight_mode_declared';
        } else if (event is DisarmRequested) {
          next = ProtectionState.disarmed;
          reason = 'disarm_requested';
        } else if (isDegradation(event)) {
          next = ProtectionState.degraded;
          reason = _degradedReason(event);
        } else if (event is AnchorConfirmed ||
            event is AnchorRecovered ||
            event is PrerequisitesValidated) {
          reason = 'anchor_still_present';
        } else {
          accepted = false;
        }
        break;

      case ProtectionState.grace:
        if (event is AnchorRecovered || event is AnchorConfirmed) {
          next = ProtectionState.protected;
          reason = 'anchor_recovered';
        } else if (event is GraceExpired) {
          final deadline = _graceDeadlineMicros;
          if (deadline != null && event.monotonicMicros >= deadline) {
            next = ProtectionState.alarm;
            reason = 'grace_expired';
          } else {
            reason = 'grace_not_expired';
          }
        } else if (event is RadioOff) {
          next = ProtectionState.challenge;
          reason = 'radio_off_verification_required';
        } else if (event is DisarmRequested) {
          next = ProtectionState.disarmed;
          reason = 'disarm_requested';
        } else if (isDegradation(event)) {
          // D-1 (ADR-0016): monitoring lost while the anchor is already absent is a
          // separation we can no longer observe. Fail secure instead of dropping the alarm.
          next = ProtectionState.alarm;
          reason = 'degraded_while_anchor_absent:${_degradedReason(event)}';
        } else if (event is AnchorLost) {
          reason = 'anchor_still_absent';
        } else {
          accepted = false;
        }
        break;

      case ProtectionState.challenge:
        if (event is ChallengeConfirmed) {
          next = ProtectionState.flight;
          reason = 'challenge_confirmed_flight_mode';
        } else if (event is ChallengeExpired) {
          next = ProtectionState.alarm;
          reason = 'challenge_not_confirmed';
        } else if (event is AnchorRecovered || event is AnchorConfirmed) {
          // The challenge deadline is fixed: a returning anchor ends it, nothing else extends it.
          next = ProtectionState.protected;
          reason = 'anchor_present_during_challenge';
        } else {
          accepted = false;
        }
        break;

      case ProtectionState.flight:
        // Flight mode ends only by RadioOn (radio back after airplane mode, or the owner ending
        // it), by the maximum duration, or by disarm. A present anchor does NOT end it: the owner
        // may declare it while still connected, before switching airplane mode on.
        if (event is RadioOn) {
          next = ProtectionState.arming;
          _revalidating = true;
          reason = 'flight_mode_exit_revalidating';
        } else if (event is FlightExpired) {
          next = ProtectionState.challenge;
          reason = 'flight_mode_max_duration';
        } else if (event is DisarmRequested) {
          next = ProtectionState.disarmed;
          reason = 'disarm_requested';
        } else {
          accepted = false;
        }
        break;

      case ProtectionState.alarm:
        if (event is AlarmDismissRequested) {
          reason = 'dismissal_authentication_required';
        } else if (event is AlarmDismissed) {
          next = ProtectionState.disarmed;
          reason = 'alarm_authenticated_dismissal';
        } else if (event is AnchorRecovered || event is AnchorConfirmed) {
          // D-2 (ADR-0016): by default only authentication dismisses a real alarm.
          if (_policy.autoClearAlarmOnRecovery) {
            next = ProtectionState.protected;
            reason = 'anchor_recovered_after_alarm';
          } else {
            accepted = false;
            reason = 'alarm_persists_authentication_required';
          }
        } else {
          accepted = false;
        }
        break;

      case ProtectionState.degraded:
        if (event is DisarmRequested) {
          next = ProtectionState.disarmed;
          reason = 'disarm_requested';
        } else if (event is RuntimeRecovered || event is ServiceRestarted) {
          next = ProtectionState.arming;
          _revalidating = true;
          reason = 'runtime_recovered_revalidation_required';
        } else if (event is RuntimeDegraded ||
            event is PermissionLost ||
            event is BluetoothDisabled) {
          reason = _degradedReason(event);
        } else {
          accepted = false;
        }
        break;
    }

    if (next != ProtectionState.arming) {
      _revalidating = false;
    }

    if (next != ProtectionState.grace) {
      _graceDeadlineMicros = null;
    }

    _state = next;
    return TransitionResult(
      previous: previous,
      current: next,
      reason: reason,
      monotonicMicros: event.monotonicMicros,
      graceDeadlineMicros: _graceDeadlineMicros,
      accepted: accepted,
    );
  }

  String _degradedReason(ProtectionEvent event) {
    return switch (event) {
      RuntimeDegraded(:final reason) => 'runtime_degraded:$reason',
      PermissionLost(:final permission) => 'permission_lost:$permission',
      BluetoothDisabled() => 'bluetooth_disabled',
      ServiceRestarted() => 'service_restarted_revalidation_required',
      _ => 'runtime_degraded',
    };
  }
}
