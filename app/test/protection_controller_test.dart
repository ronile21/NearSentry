import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:nearsentry/src/controllers/protection_controller.dart';
import 'package:nearsentry_domain/nearsentry_domain.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  const channel = MethodChannel('nearsentry/control');
  final calls = <String>[];
  var snapshotState = 'disarmed';
  var dismissalResult = true;
  Object? failure;
  String? armError;
  String? dismissError;

  setUp(() {
    calls.clear();
    snapshotState = 'disarmed';
    dismissalResult = true;
    failure = null;
    armError = null;
    dismissError = null;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
      calls.add(call.method);
      if (failure != null) {
        throw PlatformException(code: 'NEARSENTRY_ERROR', message: '$failure');
      }
      switch (call.method) {
        case 'getCurrentSnapshot':
          return <Object?, Object?>{
            'state': snapshotState,
            'message': 'm',
            'prerequisites': <Object?>[],
          };
        case 'getSettings':
          return <Object?, Object?>{'graceSeconds': 3};
        case 'getRecentTelemetry':
        case 'getAvailableAnchors':
          return <Object?>[];
        case 'arm':
          if (armError != null) {
            throw PlatformException(
                code: 'NEARSENTRY_ERROR', message: armError);
          }
          snapshotState = 'arming';
          return null;
        case 'requestAuthenticatedDismissal':
          if (dismissError != null) {
            throw PlatformException(
                code: 'AUTH_UNAVAILABLE', message: dismissError);
          }
          if (dismissalResult) snapshotState = 'disarmed';
          return dismissalResult;
        default:
          return null;
      }
    });
  });

  tearDown(() {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, null);
  });

  test('initialize loads snapshot, settings, telemetry and anchors', () async {
    final controller = ProtectionController();
    await controller.initialize();
    expect(controller.loading, isFalse);
    expect(controller.error, isNull);
    expect(controller.snapshot.state, ProtectionState.disarmed);
    expect(
      calls,
      containsAll(<String>[
        'getSettings',
        'getCurrentSnapshot',
        'getRecentTelemetry',
        'getAvailableAnchors',
      ]),
    );
    controller.dispose();
  });

  test('arm asks native to arm and then refreshes the state', () async {
    final controller = ProtectionController();
    await controller.initialize();
    await controller.arm();
    expect(calls, contains('arm'));
    expect(controller.snapshot.state, ProtectionState.arming);
    controller.dispose();
  });

  test('a native failure is surfaced, never swallowed as healthy', () async {
    final controller = ProtectionController();
    failure = 'runtime unreachable';
    await controller.initialize();
    expect(
        controller.error, contains('Unable to reach the protection runtime'));
    controller.dispose();
  });

  test('successful dismissal refreshes; a cancelled one leaves state alone',
      () async {
    final controller = ProtectionController();
    await controller.initialize();

    dismissalResult = false;
    final before = calls.where((c) => c == 'getCurrentSnapshot').length;
    await controller.requestDismissal();
    expect(calls.where((c) => c == 'getCurrentSnapshot').length, before);

    dismissalResult = true;
    await controller.requestDismissal();
    expect(calls.where((c) => c == 'getCurrentSnapshot').length, before + 1);
    controller.dispose();
  });

  test('onboarding completion is persisted through the bridge', () async {
    final controller = ProtectionController();
    await controller.initialize();
    await controller.completeOnboarding();
    expect(controller.settings.onboardingComplete, isTrue);
    expect(calls, contains('updateSettings'));
    controller.dispose();
  });

  test('a refused arm is surfaced to the user and never swallowed', () async {
    final controller = ProtectionController();
    await controller.initialize();
    armError =
        'Required Android prerequisites are not satisfied: bluetoothEnabled';
    await controller.arm();
    expect(controller.actionError, contains('bluetoothEnabled'));
    expect(controller.snapshot.state, ProtectionState.disarmed);

    armError = null;
    await controller.arm();
    expect(controller.actionError, isNull);
    controller.dispose();
  });

  test('unavailable authentication is explained and does not dismiss',
      () async {
    final controller = ProtectionController();
    snapshotState = 'alarm';
    await controller.initialize();
    dismissError = 'No screen lock or biometric is set up.';
    await controller.requestDismissal();
    expect(controller.actionError, contains('screen lock'));
    expect(controller.snapshot.state, ProtectionState.alarm);
    controller.dismissActionError();
    expect(controller.actionError, isNull);
    controller.dispose();
  });
}
