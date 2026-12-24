import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:nearsentry/src/controllers/protection_controller.dart';
import 'package:nearsentry/src/screens/feature_screens.dart';
import 'package:nearsentry/src/screens/link_screen.dart';
import 'package:nearsentry/src/screens/profiles_screen.dart';
import 'package:nearsentry/src/screens/tools_screen.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel('nearsentry/control');
  final calls = <MethodCall>[];
  var journalIntact = true;
  var diagnosticsAnswer = true;
  var extra = <Object?, Object?>{};

  setUp(() {
    calls.clear();
    journalIntact = true;
    diagnosticsAnswer = true;
    extra = <Object?, Object?>{};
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
            ...extra,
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
            'types': <Object?>['alarm', 'arm'],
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
              'startedEpochSeconds': 1700000000,
              'fixAgeSeconds': 120,
              'fixProvider': 'gps',
              'durationMs': 9000,
            },
            <Object?, Object?>{
              'id': 'b',
              'trigger': 'anchor_lost',
              'stage': 'warning',
              'outcome': 'recovered',
              'latitude': 32.081,
              'longitude': 34.781,
              'accuracyM': 8.0,
              'startedEpochSeconds': 1700000100,
            },
            <Object?, Object?>{
              'id': 'c',
              'trigger': 'anchor_lost',
              'stage': 'warning',
              'outcome': 'recovered',
              'startedEpochSeconds': 1700000200,
            },
          ];
        case 'queryDiagnostics':
          if (!diagnosticsAnswer) return null;
          return <Object?, Object?>{
            'checkedEpochSeconds': 1700000000,
            'runs': 3,
            'checks': <Object?>[
              <Object?, Object?>{
                'id': 'bluetoothEnabled',
                'status': 'unavailable',
                'reason': 'off',
                'failedRuns': 3
              },
              <Object?, Object?>{
                'id': 'signal',
                'status': 'unsupported',
                'reason': 'unavailable',
                'failedRuns': 0
              },
            ],
            'findings': <Object?>[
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
            ]
          };
        case 'queryReliability':
          return <Object?, Object?>{
            'armedMs': 7200000,
            'protectedRatio': 0.99,
            'graceEntries': 4,
            'recoveredRatio': 0.75,
            'meanRecoveryMs': 1500,
            'alarms': 1,
            'degradations': 0,
            'window': <Object?, Object?>{
              'definitionVersion': 1,
              'incidents': 5,
              'recovered': 4,
              'reachedAlarm': 1,
              'recoverySamples': 3,
              'recoveryMissing': 1,
              'recoveryMedianMs': 2000,
              'historyFull': true,
            },
            'power': <Object?, Object?>{
              'wakeLockMs': 5000,
              'healthTicks': 10,
              'watchMessages': 3
            },
          };
        case 'previewRestore':
          return <Object?>[
            <Object?, Object?>{'field': 'graceSeconds', 'from': '3', 'to': '5'},
          ];
        case 'exportJournal':
          return 'JOURNAL-TEXT';
        case 'requestAddTile':
          throw PlatformException(code: 'X', message: 'no');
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

  testWidgets('find watch shows an unanswered request as not confirmed',
      (tester) async {
    extra = {
      'findWatch': {'phase': 'unconfirmed'}
    };
    final controller = await boot();
    await tester.pumpWidget(
        MaterialApp(home: FindDevicesScreen(controller: controller)));
    expect(find.textContaining('No answer.'), findsOneWidget);
    extra = {
      'findWatch': {'phase': 'requesting'}
    };
    await controller.refresh();
    await tester.pump();
    await tester.tap(find.byKey(const Key('stopFindWatch')));
    await tester.pump();
    expect(calls.any((c) => c.method == 'findWatchStop'), isTrue);
  });

  testWidgets('recording places asks for the location permission once enabled',
      (tester) async {
    tall(tester);
    extra = {'locationPermission': 'no_permission'};
    final controller = await boot();
    await tester.pumpWidget(
        MaterialApp(home: AlarmEffectsScreen(controller: controller)));
    expect(calls.any((c) => c.method == 'requestPrerequisiteAction'), isFalse);
    await tester.tap(find.byKey(const Key('feature_recordLocation')));
    await tester.pumpAndSettle();
    final call =
        calls.lastWhere((c) => c.method == 'requestPrerequisiteAction');
    expect(call.arguments, {'id': 'locationPermission'});
  });

  testWidgets('pairing: code, confirmation on both sides, failure reason',
      (tester) async {
    tall(tester);
    extra = {
      'state': 'disarmed',
      'link': {
        'paired': false,
        'pairing': {'phase': 'idle'}
      }
    };
    final controller = await boot();
    await tester
        .pumpWidget(MaterialApp(home: LinkScreen(controller: controller)));
    expect(find.text('Not paired: messages are not verified'), findsOneWidget);
    await tester.tap(find.byKey(const Key('beginPairing')));
    await tester.pumpAndSettle();
    expect(calls.any((c) => c.method == 'beginPairing'), isTrue);

    extra['link'] = {
      'paired': false,
      'pairing': {'phase': 'compare', 'code': '528354'}
    };
    await controller.refresh();
    await tester.pump();
    expect(find.text('528354'), findsOneWidget);
    expect(find.byKey(const Key('beginPairing')), findsNothing);
    await tester.tap(find.byKey(const Key('confirmPairing')));
    await tester.pumpAndSettle();
    expect(calls.any((c) => c.method == 'confirmPairing'), isTrue);

    extra['link'] = {
      'paired': false,
      'pairing': {'phase': 'failed', 'reason': 'bad_proof'}
    };
    await controller.refresh();
    await tester.pump();
    expect(find.textContaining('could not prove'), findsOneWidget);
  });

  testWidgets('pairing cannot start while protection is on', (tester) async {
    tall(tester);
    extra = {
      'link': {'paired': true, 'keyLost': true}
    };
    final controller = await boot();
    await tester
        .pumpWidget(MaterialApp(home: LinkScreen(controller: controller)));
    expect(find.text('The key was lost. Pair again.'), findsOneWidget);
    expect(
        tester
            .widget<ButtonStyleButton>(find.byKey(const Key('beginPairing')))
            .onPressed,
        isNull);
  });

  testWidgets('a place rule sends no coordinates through the UI',
      (tester) async {
    tall(tester);
    extra = {
      'profiles': [
        {'id': 'home', 'name': 'Home', 'graceSeconds': 6, 'builtIn': true}
      ],
    };
    final controller = await boot();
    await tester
        .pumpWidget(MaterialApp(home: ProfilesScreen(controller: controller)));
    await tester.tap(find.byKey(const Key('addPlaceRule')));
    await tester.pumpAndSettle();
    await tester.tap(find.byType(SimpleDialogOption).first);
    await tester.pumpAndSettle();
    final args =
        calls.lastWhere((c) => c.method == 'saveRule').arguments as Map;
    expect(args['useCurrentLocation'], isTrue);
    expect(args.containsKey('latitude'), isFalse);
  });

  testWidgets('a refused shortcut explains the manual way', (tester) async {
    tall(tester);
    final controller = await boot();
    await tester.pumpWidget(
        MaterialApp(home: Scaffold(body: ToolsScreen(controller: controller))));
    await tester.tap(find.byKey(const Key('requestAddTile')));
    await tester.pump();
    expect(find.textContaining('cannot add it from here'), findsOneWidget);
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

  testWidgets('incident details, label, deletion and filters', (tester) async {
    tall(tester);
    final controller = await boot();
    await tester
        .pumpWidget(MaterialApp(home: IncidentsScreen(controller: controller)));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const Key('incident_a')));
    await tester.pumpAndSettle();
    expect(find.textContaining('Position was 2'), findsOneWidget);
    await tester.tap(find.byKey(const Key('label_false_alarm_a')));
    await tester.pumpAndSettle();
    expect(calls.lastWhere((c) => c.method == 'labelIncident').arguments,
        {'id': 'a', 'label': 'false_alarm'});
    await tester.tap(find.byKey(const Key('delete_a')));
    await tester.pumpAndSettle();
    expect(calls.lastWhere((c) => c.method == 'deleteIncident').arguments,
        {'id': 'a'});
    await tester.tap(find.byKey(const Key('alarmsOnly')));
    await tester.pumpAndSettle();
    expect(find.byKey(const Key('incident_b')), findsNothing);
    await tester.tap(find.text('Last 7 days'));
    await tester.pumpAndSettle();
    expect(find.byKey(const Key('incident_a')), findsNothing);
  });

  testWidgets('an incident without a position says so', (tester) async {
    tall(tester);
    final controller = await boot();
    await tester
        .pumpWidget(MaterialApp(home: IncidentsScreen(controller: controller)));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const Key('incident_c')));
    await tester.pumpAndSettle();
    expect(find.text('No position was recorded.'), findsOneWidget);
  });

  testWidgets('journal filters are sent to native and export is copied',
      (tester) async {
    tall(tester);
    String? copied;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(SystemChannels.platform, (call) async {
      if (call.method == 'Clipboard.setData') {
        copied = (call.arguments as Map)['text'] as String?;
      }
      return null;
    });
    final controller = await boot();
    await tester
        .pumpWidget(MaterialApp(home: JournalScreen(controller: controller)));
    await tester.pumpAndSettle();
    await tester.enterText(find.byKey(const Key('journalSearch')), 'lost');
    await tester.testTextInput.receiveAction(TextInputAction.search);
    await tester.pumpAndSettle();
    await tester.tap(find.text('Last 7 days'));
    await tester.pumpAndSettle();
    expect(calls.lastWhere((c) => c.method == 'queryJournal').arguments,
        {'type': null, 'text': 'lost', 'days': 7});
    await tester.tap(find.byKey(const Key('exportJournal')));
    await tester.pumpAndSettle();
    expect(copied, 'JOURNAL-TEXT');
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(SystemChannels.platform, null);
  });

  testWidgets('no diagnostics answer is reported as a failure, not as healthy',
      (tester) async {
    diagnosticsAnswer = false;
    final controller = await boot();
    await tester
        .pumpWidget(MaterialApp(home: SelfCheckScreen(controller: controller)));
    await tester.pump(const Duration(seconds: 3));
    await tester.pumpAndSettle();
    expect(find.text('The check could not run.'), findsOneWidget);
    expect(find.textContaining('No problems'), findsNothing);
  });

  testWidgets('restore shows the changes first and only then restores',
      (tester) async {
    tall(tester);
    final controller = await boot();
    await tester
        .pumpWidget(MaterialApp(home: BackupScreen(controller: controller)));
    await tester.enterText(
        find.byKey(const Key('backupPassphrase')), 'long enough passphrase');
    await tester.enterText(find.byKey(const Key('backupText')), 'BACKUP');
    await tester.tap(find.byKey(const Key('restoreBackup')));
    await tester.pumpAndSettle();
    expect(find.text('Grace: 3 → 5'), findsOneWidget);
    expect(calls.any((c) => c.method == 'restoreBackup'), isFalse);
    await tester.tap(find.byKey(const Key('confirmRestore')));
    await tester.pumpAndSettle();
    expect(calls.any((c) => c.method == 'restoreBackup'), isTrue);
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
    await tester.pump(const Duration(seconds: 3));
    await tester.pumpAndSettle();
    expect(calls.any((c) => c.method == 'startDiagnostics'), isTrue);
    expect(
        find.textContaining('failed 3 times in recent checks'), findsOneWidget);
    expect(find.text('1 problem(s) reduce protection'), findsOneWidget);
    await tester.tap(find.byKey(const Key('repair_prereq:bluetoothEnabled')));
    await tester.pump(const Duration(seconds: 3));
    await tester.pumpAndSettle();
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
    expect(find.text('4 / 5'), findsOneWidget);
    expect(find.textContaining('history is full'), findsOneWidget);
    await tester.tap(find.byKey(const Key('window_7')));
    await tester.pumpAndSettle();
    expect(calls.lastWhere((c) => c.method == 'queryReliability').arguments,
        {'days': 7});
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
