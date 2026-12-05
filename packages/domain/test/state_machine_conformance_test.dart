import 'dart:convert';
import 'dart:io';

import 'package:nearsentry_domain/nearsentry_domain.dart';
import 'package:test/test.dart';

/// Conformance against docs/02-specifications/state_machine_vectors.json, the same
/// table the Android enforcement engine is verified against. A divergence between
/// the Dart reference and the native engine fails one of the two suites.
void main() {
  final file = File('../../docs/02-specifications/state_machine_vectors.json');
  final doc = jsonDecode(file.readAsStringSync()) as Map<String, dynamic>;
  final vectors = (doc['vectors'] as List).cast<Map<String, dynamic>>();

  ProtectionEvent event(String name, int ms) {
    final t = ms * 1000;
    return switch (name) {
      'arm' => ArmRequested(t),
      'disarm' => DisarmRequested(t),
      'anchor_present' => AnchorConfirmed(t),
      'anchor_absent' => AnchorLost(t),
      'grace_expired_early' || 'grace_expired_due' => GraceExpired(t),
      'degraded' => RuntimeDegraded(t, 'vector'),
      'runtime_recovered' => RuntimeRecovered(t),
      'authenticated_dismissal' => AlarmDismissed(t),
      'service_restarted' => ServiceRestarted(t),
      'radio_off' => RadioOff(t),
      'radio_on' => RadioOn(t),
      'challenge_confirmed' => ChallengeConfirmed(t),
      'challenge_expired' => ChallengeExpired(t),
      'declare_flight' => FlightDeclared(t),
      'revalidation_expired' => RevalidationExpired(t),
      'flight_expired' => FlightExpired(t),
      _ => throw ArgumentError('unknown event $name'),
    };
  }

  int setupTime(String name) => switch (name) {
        'arm' => 0,
        'anchor_present' => 1,
        'anchor_absent' => 100,
        'grace_expired_due' => 3100,
        'degraded' => 100,
        'radio_off' => 100,
        'declare_flight' => 100,
        'runtime_recovered' => 200,
        _ => throw ArgumentError('unknown setup event $name'),
      };

  int testTime(String name) => switch (name) {
        'grace_expired_early' => 3099,
        'grace_expired_due' => 3100,
        _ => 5000,
      };

  test(
      'vector file is complete: 8 states (+ re-validation) x 17 events + policy vectors',
      () {
    expect(vectors, hasLength(9 * 17 + 2));
  });

  for (final vector in vectors) {
    final from = vector['from'] as String;
    final name = vector['event'] as String;
    final variant = vector['variant'] as String?;
    final policyName = vector['policy'] as String?;
    final label = '$from${variant == null ? '' : '($variant)'}'
        '${policyName == null ? '' : '[$policyName]'}';
    test('$label + $name -> ${vector['to']}', () {
      final engine = ProtectionEngine(
        policy: ProtectionPolicy(
          gracePeriod: Duration(milliseconds: doc['gracePeriodMs'] as int),
          autoClearAlarmOnRecovery: policyName == 'auto_clear',
        ),
      );
      for (final step in (vector['setup'] as List).cast<String>()) {
        engine.apply(event(step, setupTime(step)));
      }
      expect(engine.state.name, from, reason: 'setup must reach $from');

      final result = engine.apply(event(name, testTime(name)));
      expect(engine.state.name, vector['to']);
      expect(result.accepted, vector['accepted']);
    });
  }
}
