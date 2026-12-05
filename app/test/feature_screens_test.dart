import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:nearsentry/src/controllers/protection_controller.dart';
import 'package:nearsentry/src/screens/feature_screens.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel('nearsentry/control');
  final calls = <MethodCall>[];
  var journalIntact = true;

  setUp(() {
    calls.clear();
    journalIntact = true;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
      calls.add(call);
      switch (call.method) {
        case 'getCurrentSnapshot':
          return <Object?, Object?>{
            'state': 'protected',
            'message': 'ok',
            'anchorName': 'Fenix 7X',
            'prerequisites': <Object?>[],
            'features': <Object?, Object?>{
              'elevatedStage': true,
              'watchAlert': true,
              'flashEnabled': false,
              'silentMode': false,
              'phoneLockOnTheft': false,
              'bidirectional': true,
              'findPhone': true,
              'recordLocation': false,
            },
            'phoneLock': 'not_granted',
            'locatingPhone': true,
          };
        case 'getSettings':
          return <Object?, Object?>{
            'onboardingComplete': true,
            'graceSeconds': 3,
            'soundEnabled': true,
            'vibrationEnabled': true,
            'telemetryRetention': 250,
            'simulationMode': false,
          };
        case 'getRecentTelemetry':
        case 'getAvailableAnchors':
          return <Object?>[];
        case 'queryJournal':
          return <Object?, Object?>{
            'intact': journalIntact,
            'entries': <Object?>[
              <Object?, Object?>{
                'seq': 2,
                'epochSeconds': 1000,
                'type': 'alarm',
                'detail': 'anchor_lost'
              },
            ],
          };
        case 'queryIncidents':
          return <Object?>[
            <Object?, Object?>{
              'id': 'a',
              'trigger': 'anchor_lost',
              'stage': 'full',
              'outcome': 'dismissed',
              'latitude': 32.08,
              'longitude': 34.78,
              'accuracyM': 12.0,
            },
            <Object?, Object?>{
              'id': 'b',
              'trigger': 'anchor_lost',
              'stage': 'warning',
              'outcome': 'recovered',
              'latitude': 32.081,
              'longitude': 34.781,
              'accuracyM': 8.0,
            },
          ];
        case 'queryDiagnostics':
          return <Object?>[
            <Object?, Object?>{
              'id': 'prereq:bluetoothEnabled',
              'severity': 'high',
              'title': 'Bluetooth is not ready',
              'guidance': 'off',
              'repair': 'open_bluetooth_settings',
            },
            <Object?, Object?>{
              'id': 'signal_unavailable',
              'severity': 'info',
              'title': 'Signal strength is not available',
              'guidance': 'g',
              'repair': null,
            },
          ];
        case 'queryReliability':
          return <Object?, Object?>{
            'armedMs': 7200000,
            'protectedRatio': 0.99,
            'graceEntries': 4,
            'recoveredRatio': 0.75,
            'meanRecoveryMs': 1500,
            'alarms': 1,
            'degradations': 0,
            'power': <Object?, Object?>{
              'wakeLockMs': 5000,
              'healthTicks': 10,
              'watchMessages': 3
            },
          };
        case 'exportBackup':
          return 'BACKUP-TEXT';
        default:
          return true;
      }
    });
  });

  tearDown(() {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, null);
  });

  void tall(WidgetTester tester) {
    tester.view.physicalSize = const Size(900, 4000);
    tester.view.devicePixelRatio = 1.0;
    addTearDown(tester.view.reset);
  }

  Future<ProtectionController> boot() async {
    final controller = ProtectionController();
    await controller.initialize();
    return controller;
  }

  testWidgets('effects screen toggles a switch through the native control path',
      (tester) async {
    tall(tester);
    final controller = await boot();
    await tester.pumpWidget(
        MaterialApp(home: AlarmEffectsScreen(controller: controller)));
    await tester.tap(find.byKey(const Key('feature_flashEnabled')));
    await tester.pump();
    final call = calls.lastWhere((c) => c.method == 'updateFeatures');
    expect(call.arguments, {'flashEnabled': true});
    // Phone lock is not granted: the grant button is offered instead of a switch.
    expect(find.byKey(const Key('grantPhoneLock')), findsOneWidget);
    expect(find.byKey(const Key('feature_phoneLockOnTheft')), findsNothing);
  });

  testWidgets('find screen shows ringing state and can stop it',
      (tester) async {
    final controller = await boot();
    await tester.pumpWidget(
        MaterialApp(home: FindDevicesScreen(controller: controller)));
    await tester.tap(find.byKey(const Key('stopFindPhone')));
    await tester.pump();
    expect(calls.any((c) => c.method == 'findPhoneStop'), isTrue);
    await tester.tap(find.byKey(const Key('findWatch')));
    await tester.pump();
    expect(calls.any((c) => c.method == 'findWatch'), isTrue);
  });

  testWidgets('incidents screen draws a local map without any network',
      (tester) async {
    final controller = await boot();
    await tester
        .pumpWidget(MaterialApp(home: IncidentsScreen(controller: controller)));
    await tester.pumpAndSettle();
    expect(find.byKey(const Key('incidentMap')), findsOneWidget);
    expect(find.byKey(const Key('incident_a')), findsOneWidget);
  });

  testWidgets('journal screen shows a failed integrity check loudly',
      (tester) async {
    journalIntact = false;
    final controller = await boot();
    await tester
        .pumpWidget(MaterialApp(home: JournalScreen(controller: controller)));
    await tester.pumpAndSettle();
    expect(find.text('Journal integrity check FAILED'), findsOneWidget);
  });

  testWidgets('self check offers a repair that maps to a prerequisite action',
      (tester) async {
    final controller = await boot();
    await tester
        .pumpWidget(MaterialApp(home: SelfCheckScreen(controller: controller)));
    await tester.pumpAndSettle();
    expect(find.text('1 problem(s) reduce protection'), findsOneWidget);
    await tester.tap(find.byKey(const Key('repair_prereq:bluetoothEnabled')));
    await tester.pump(const Duration(milliseconds: 400));
    final call =
        calls.lastWhere((c) => c.method == 'requestPrerequisiteAction');
    expect(call.arguments, {'id': 'bluetoothEnabled'});
    expect(SelfCheckScreen.prerequisiteFor('open_bluetooth_settings'),
        'bluetoothEnabled');
    expect(SelfCheckScreen.prerequisiteFor('enroll_anchor'), isNull);
  });

  testWidgets('reliability screen shows counters and the no-battery-claim note',
      (tester) async {
    tall(tester);
    final controller = await boot();
    await tester.pumpWidget(
        MaterialApp(home: ReliabilityScreen(controller: controller)));
    await tester.pumpAndSettle();
    expect(find.text('99.0 %'), findsOneWidget);
    expect(
        find.textContaining('Battery drain is not measured'), findsOneWidget);
  });

  testWidgets('backup export refuses a short passphrase before calling native',
      (tester) async {
    final controller = await boot();
    await tester
        .pumpWidget(MaterialApp(home: BackupScreen(controller: controller)));
    await tester.enterText(find.byKey(const Key('backupPassphrase')), 'short');
    await tester.tap(find.byKey(const Key('exportBackup')));
    await tester.pump();
    expect(calls.any((c) => c.method == 'exportBackup'), isFalse);
    await tester.enterText(
        find.byKey(const Key('backupPassphrase')), 'long enough passphrase');
    await tester.tap(find.byKey(const Key('exportBackup')));
    await tester.pumpAndSettle();
    expect(calls.any((c) => c.method == 'exportBackup'), isTrue);
    expect(find.text('BACKUP-TEXT'), findsOneWidget);
  });
}
