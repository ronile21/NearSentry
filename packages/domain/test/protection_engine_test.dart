import 'package:nearsentry_domain/nearsentry_domain.dart';
import 'package:test/test.dart';

void main() {
  group('ProtectionEngine', () {
    test('arm, validate, disconnect, recover', () {
      final engine = ProtectionEngine();
      expect(
          engine.apply(const ArmRequested(0)).current, ProtectionState.arming);
      expect(
        engine
            .apply(const PrerequisitesValidated(1, anchorPresent: true))
            .current,
        ProtectionState.protected,
      );

      final lost = engine.apply(const AnchorLost(2));
      expect(lost.current, ProtectionState.grace);
      expect(lost.graceDeadlineMicros, 3000002);

      final recovered = engine.apply(const AnchorRecovered(2000000));
      expect(recovered.current, ProtectionState.protected);
      expect(engine.graceDeadlineMicros, isNull);
    });

    test('grace expires exactly after monotonic deadline', () {
      final engine = ProtectionEngine();
      engine.apply(const ArmRequested(0));
      engine.apply(const AnchorConfirmed(1));
      engine.apply(const AnchorLost(100));

      final early = engine.apply(const GraceExpired(3000099));
      expect(early.current, ProtectionState.grace);

      final expired = engine.apply(const GraceExpired(3000100));
      expect(expired.current, ProtectionState.alarm);
    });

    test('duplicate disconnect does not extend deadline', () {
      final engine = ProtectionEngine();
      engine.apply(const ArmRequested(0));
      engine.apply(const AnchorConfirmed(1));
      final first = engine.apply(const AnchorLost(100));
      final second = engine.apply(const AnchorLost(500000));

      expect(second.current, ProtectionState.grace);
      expect(second.graceDeadlineMicros, first.graceDeadlineMicros);
    });

    ProtectionEngine alarmed({bool autoClear = false}) {
      final engine = ProtectionEngine(
        policy: ProtectionPolicy(autoClearAlarmOnRecovery: autoClear),
      );
      engine.apply(const ArmRequested(0));
      engine.apply(const AnchorConfirmed(1));
      engine.apply(const AnchorLost(2));
      engine.apply(const GraceExpired(3000002));
      expect(engine.state, ProtectionState.alarm);
      return engine;
    }

    ProtectionEngine protectedEngine() {
      final engine = ProtectionEngine();
      engine.apply(const ArmRequested(0));
      engine.apply(const AnchorConfirmed(1));
      return engine;
    }

    test('D-2: by default a returning anchor does not clear an alarm', () {
      final engine = alarmed();
      final result = engine.apply(const AnchorRecovered(4000000));
      expect(result.accepted, isFalse);
      expect(result.current, ProtectionState.alarm);
      expect(result.reason, 'alarm_persists_authentication_required');
      // Only authentication ends it.
      expect(
        engine.apply(const AlarmDismissed(5000000)).current,
        ProtectionState.disarmed,
      );
    });

    test('D-2: opt-in policy lets the returning anchor clear the alarm', () {
      final engine = alarmed(autoClear: true);
      final recovered = engine.apply(const AnchorRecovered(4000000));
      expect(recovered.current, ProtectionState.protected);
      expect(recovered.reason, 'anchor_recovered_after_alarm');
    });

    test('D-1: losing monitoring while the anchor is absent escalates to alarm',
        () {
      for (final event in <ProtectionEvent>[
        const RuntimeDegraded(1000000, 'monitor'),
        const PermissionLost(1000000, 'bluetooth'),
        const BluetoothDisabled(1000000),
        const ServiceRestarted(1000000),
      ]) {
        final engine = protectedEngine();
        engine.apply(const AnchorLost(2));
        final result = engine.apply(event);
        expect(result.current, ProtectionState.alarm, reason: '$event');
        expect(result.reason, startsWith('degraded_while_anchor_absent:'));
      }
    });

    test('D-1: degradation while the anchor is present is still only degraded',
        () {
      final engine = protectedEngine();
      expect(
        engine.apply(const RuntimeDegraded(2, 'monitor')).current,
        ProtectionState.degraded,
      );
    });

    test('radio loss while protected requires verification; timeout alarms',
        () {
      final engine = protectedEngine();
      expect(
          engine.apply(const RadioOff(10)).current, ProtectionState.challenge);
      // Nothing but confirmation, the anchor returning or expiry moves a challenge.
      for (final event in <ProtectionEvent>[
        const DisarmRequested(11),
        const RadioOn(11),
        const AnchorLost(11),
        const RuntimeDegraded(11, 'x'),
        const FlightDeclared(11),
      ]) {
        final r = engine.apply(event);
        expect(r.accepted, isFalse, reason: '$event');
        expect(engine.state, ProtectionState.challenge);
      }
      expect(engine.apply(const ChallengeExpired(30)).current,
          ProtectionState.alarm);
    });

    test('radio loss during grace also challenges instead of dropping alarm',
        () {
      final engine = protectedEngine();
      engine.apply(const AnchorLost(2));
      expect(
          engine.apply(const RadioOff(3)).current, ProtectionState.challenge);
    });

    test('confirmed challenge enters flight mode without alarm', () {
      final engine = protectedEngine();
      engine.apply(const RadioOff(10));
      expect(engine.apply(const ChallengeConfirmed(20)).current,
          ProtectionState.flight);
    });

    test(
        'flight mode ignores link loss but exit re-validates and never disarms',
        () {
      final engine = protectedEngine();
      expect(engine.apply(const FlightDeclared(5)).current,
          ProtectionState.flight);
      expect(engine.apply(const AnchorLost(6)).current, ProtectionState.flight);

      expect(engine.apply(const RadioOn(7)).current, ProtectionState.arming);
      expect(engine.revalidating, isTrue);
      // Anchor absent while re-validating is awaited, not a silent disarm.
      final absent = engine.apply(const AnchorLost(8));
      expect(absent.current, ProtectionState.arming);
      expect(absent.accepted, isTrue);
      expect(engine.apply(const RevalidationExpired(60000000)).current,
          ProtectionState.alarm);
    });

    test('anchor present after flight exit returns to protected', () {
      final engine = protectedEngine();
      engine.apply(const FlightDeclared(5));
      engine.apply(const RadioOn(7));
      expect(engine.apply(const AnchorConfirmed(8)).current,
          ProtectionState.protected);
      expect(engine.revalidating, isFalse);
    });

    test('a present anchor does not end a declared flight mode', () {
      final engine = protectedEngine();
      engine.apply(const FlightDeclared(5));
      final result = engine.apply(const AnchorConfirmed(6));
      expect(result.accepted, isFalse);
      expect(engine.state, ProtectionState.flight);
    });

    test('flight cannot be declared unless protected', () {
      final engine = ProtectionEngine();
      expect(engine.apply(const FlightDeclared(1)).accepted, isFalse);
      engine.apply(const ArmRequested(2));
      expect(engine.apply(const FlightDeclared(3)).accepted, isFalse);
      engine.apply(const AnchorConfirmed(4));
      engine.apply(const AnchorLost(5));
      expect(engine.apply(const FlightDeclared(6)).accepted, isFalse);
    });

    test('flight maximum duration raises a challenge', () {
      final engine = protectedEngine();
      engine.apply(const FlightDeclared(5));
      expect(engine.apply(const FlightExpired(99)).current,
          ProtectionState.challenge);
    });

    test('degraded recovery that finds the anchor absent no longer disarms',
        () {
      final engine = protectedEngine();
      engine.apply(const RuntimeDegraded(2, 'service'));
      engine.apply(const RuntimeRecovered(3));
      final absent = engine.apply(const AnchorLost(4));
      expect(absent.current, ProtectionState.arming);
      expect(engine.apply(const RevalidationExpired(9)).current,
          ProtectionState.alarm);
    });

    test('a fresh arm with the anchor absent still refuses to arm', () {
      final engine = ProtectionEngine();
      engine.apply(const ArmRequested(0));
      expect(
          engine.apply(const AnchorLost(1)).current, ProtectionState.disarmed);
    });

    test('ordinary disarm cannot dismiss an active alarm', () {
      final engine = ProtectionEngine();
      engine.apply(const ArmRequested(0));
      engine.apply(const AnchorConfirmed(1));
      engine.apply(const AnchorLost(2));
      engine.apply(const GraceExpired(3000002));

      final result = engine.apply(const DisarmRequested(4000000));
      expect(result.accepted, isFalse);
      expect(result.current, ProtectionState.alarm);
    });

    test('runtime degradation requires revalidation after recovery', () {
      final engine = ProtectionEngine();
      engine.apply(const ArmRequested(0));
      engine.apply(const AnchorConfirmed(1));
      expect(
        engine.apply(const RuntimeDegraded(2, 'service')).current,
        ProtectionState.degraded,
      );
      expect(
        engine.apply(const RuntimeRecovered(3)).current,
        ProtectionState.arming,
      );
    });

    test('invalid event is explicit and does not change state', () {
      final engine = ProtectionEngine();
      final result = engine.apply(const GraceExpired(1));
      expect(result.accepted, isFalse);
      expect(result.current, ProtectionState.disarmed);
    });
  });
}
