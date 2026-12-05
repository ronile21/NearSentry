import 'package:flutter_test/flutter_test.dart';
import 'package:nearsentry/src/models/sentry_models.dart';
import 'package:nearsentry_domain/nearsentry_domain.dart';

void main() {
  group('SentrySnapshot.fromMap', () {
    test('parses a full native snapshot', () {
      final snapshot = SentrySnapshot.fromMap(<Object?, Object?>{
        'state': 'degraded',
        'serviceHealthy': true,
        'anchorName': 'Fenix 7X',
        'anchorStatus': 'unknown',
        'runtimeGeneration': 4,
        'watchSync': 'unconfirmed',
        'degradedReason': 'monitor_not_responding',
        'message': 'Monitoring cannot currently produce a trustworthy signal',
        'graceRemainingMs': 1200,
        'prerequisites': <Object?>[
          <Object?, Object?>{
            'id': 'bluetoothEnabled',
            'label': 'Bluetooth',
            'ready': false,
            'required': true,
            'detail': 'Bluetooth must be enabled',
          },
        ],
      });

      expect(snapshot.state, ProtectionState.degraded);
      expect(snapshot.watchSync, 'unconfirmed');
      expect(snapshot.degradedReason, 'monitor_not_responding');
      expect(snapshot.graceRemainingMs, 1200);
      expect(snapshot.requiredPrerequisitesReady, isFalse);
    });

    test('unknown or missing state is treated as degraded, never healthy', () {
      expect(
        SentrySnapshot.fromMap(<Object?, Object?>{'state': 'banana'}).state,
        ProtectionState.degraded,
      );
      expect(
        SentrySnapshot.fromMap(const <Object?, Object?>{}).state,
        ProtectionState.degraded,
      );
    });

    test('missing optional fields fall back to safe defaults', () {
      final snapshot = SentrySnapshot.fromMap(<Object?, Object?>{
        'state': 'protected',
      });
      expect(snapshot.watchSync, 'idle');
      expect(snapshot.degradedReason, isNull);
      expect(snapshot.prerequisites, isEmpty);
      expect(snapshot.requiredPrerequisitesReady, isTrue);
    });

    test('optional prerequisites do not block readiness', () {
      final snapshot = SentrySnapshot.fromMap(<Object?, Object?>{
        'state': 'disarmed',
        'prerequisites': <Object?>[
          <Object?, Object?>{
            'id': 'batteryOptimization',
            'ready': false,
            'required': false,
          },
        ],
      });
      expect(snapshot.requiredPrerequisitesReady, isTrue);
    });
  });

  group('flight mode, challenge and alarm clear policy', () {
    test('new states parse from the wire', () {
      expect(
        SentrySnapshot.fromMap(<Object?, Object?>{'state': 'challenge'}).state,
        ProtectionState.challenge,
      );
      final flight = SentrySnapshot.fromMap(<Object?, Object?>{
        'state': 'flight',
        'flightStartedEpochSeconds': 1700000000,
        'airplaneMode': true,
      });
      expect(flight.state, ProtectionState.flight);
      expect(flight.flightStartedEpochSeconds, 1700000000);
      expect(flight.airplaneMode, isTrue);
    });

    test('the alarm clear policy defaults to requiring authentication', () {
      expect(
        SentrySnapshot.fromMap(<Object?, Object?>{'state': 'protected'})
            .alarmClearPolicy,
        AlarmClearPolicy.requireAuth,
      );
      expect(AppSettings.defaults().alarmClearPolicy,
          AlarmClearPolicy.requireAuth);
      expect(AlarmClearPolicy.normalize('something-else'),
          AlarmClearPolicy.requireAuth);
      expect(AlarmClearPolicy.normalize(AlarmClearPolicy.autoClear),
          AlarmClearPolicy.autoClear);
    });

    test('settings round-trip the policy to and from the native side', () {
      final settings = AppSettings.defaults()
          .copyWith(alarmClearPolicy: AlarmClearPolicy.autoClear);
      expect(settings.toMap()['alarmClearPolicy'], 'auto_clear');
      expect(
          AppSettings.fromMap(settings.toMap()).alarmClearPolicy, 'auto_clear');
    });
  });
}
