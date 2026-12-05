import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:nearsentry/src/controllers/protection_controller.dart';
import 'package:nearsentry/src/screens/dashboard_screen.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel('nearsentry/control');
  var state = 'disarmed';
  String? armError;
  final calls = <String>[];

  setUp(() {
    state = 'disarmed';
    armError = null;
    calls.clear();
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
      switch (call.method) {
        case 'getCurrentSnapshot':
          return <Object?, Object?>{
            'state': state,
            'message': 'Message for $state',
            'anchorName': 'Fenix 7X',
            'degradedReason': state == 'degraded' ? 'bluetooth_off' : null,
            'prerequisites': <Object?>[],
            'challengeRemainingMs': state == 'challenge' ? 12300 : null,
          };
        case 'declareFlightMode':
        case 'confirmChallenge':
        case 'endFlightMode':
          calls.add(call.method);
          return true;
        case 'getSettings':
          return <Object?, Object?>{};
        case 'getRecentTelemetry':
        case 'getAvailableAnchors':
          return <Object?>[];
        case 'arm':
          if (armError != null) {
            throw PlatformException(
                code: 'NEARSENTRY_ERROR', message: armError);
          }
          state = 'arming';
          return null;
      }
      return null;
    });
  });

  tearDown(() {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, null);
  });

  Future<ProtectionController> pump(WidgetTester tester) async {
    final controller = ProtectionController();
    await controller.initialize();
    await tester.pumpWidget(
      MaterialApp(
        home: Scaffold(
          body: ListenableBuilder(
            listenable: controller,
            builder: (context, _) => DashboardScreen(controller: controller),
          ),
        ),
      ),
    );
    return controller;
  }

  testWidgets('a refused arm shows the reason on the dashboard',
      (tester) async {
    final controller = await pump(tester);
    armError =
        'Required Android prerequisites are not satisfied: bluetoothEnabled';
    await controller.arm();
    await tester.pump();
    expect(find.byKey(const Key('actionError')), findsOneWidget);
    expect(find.textContaining('bluetoothEnabled'), findsOneWidget);

    await tester.tap(find.byTooltip('Dismiss message'));
    await tester.pump();
    expect(find.byKey(const Key('actionError')), findsNothing);
  });

  testWidgets('a degraded runtime is not presented as protected',
      (tester) async {
    state = 'degraded';
    await pump(tester);
    expect(find.text('Protected'), findsNothing);
    expect(find.textContaining('Message for degraded'), findsOneWidget);
  });

  testWidgets('alarm state offers authenticated dismissal', (tester) async {
    state = 'alarm';
    await pump(tester);
    expect(find.text('Authenticate to dismiss alarm'), findsOneWidget);
  });

  testWidgets(
      'a challenge is never presented as healthy and offers confirmation',
      (tester) async {
    state = 'challenge';
    final controller = await pump(tester);
    expect(find.text('Is it you?'), findsOneWidget);
    expect(find.text('Protected'), findsNothing);
    expect(find.text('Alarm in 13 s'), findsOneWidget);
    expect(find.text('Disarm protection'), findsNothing);

    await tester.ensureVisible(find.byKey(const Key('confirmChallengeButton')));
    await tester.pump();
    await tester.tap(find.byKey(const Key('confirmChallengeButton')));
    await tester.pump();
    expect(calls, <String>['confirmChallenge']);
    expect(controller.actionError, isNull);
  });

  testWidgets('flight mode is shown as not monitoring and can be ended',
      (tester) async {
    state = 'flight';
    await pump(tester);
    expect(find.text('Flight mode - NOT monitoring'), findsOneWidget);
    expect(find.text('Protected'), findsNothing);
    await tester.tap(find.byKey(const Key('endFlightButton')));
    await tester.pump();
    expect(calls, <String>['endFlightMode']);
  });

  testWidgets('flight mode can only be declared while protected',
      (tester) async {
    state = 'degraded';
    await pump(tester);
    expect(find.byKey(const Key('flightButton')), findsNothing);
  });

  testWidgets(
      'declaring flight mode goes through the authenticated bridge call',
      (tester) async {
    state = 'protected';
    await pump(tester);
    await tester.tap(find.byKey(const Key('flightButton')));
    await tester.pump();
    expect(calls, <String>['declareFlightMode']);
  });
}
