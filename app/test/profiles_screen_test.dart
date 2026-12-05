import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:nearsentry/src/controllers/protection_controller.dart';
import 'package:nearsentry/src/models/sentry_models.dart';
import 'package:nearsentry/src/screens/profiles_screen.dart';
import 'package:nearsentry/src/screens/settings_screen.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel('nearsentry/control');
  final calls = <MethodCall>[];
  var activeId = '';
  var cancelNext = false;

  setUp(() {
    calls.clear();
    activeId = '';
    cancelNext = false;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
      switch (call.method) {
        case 'getCurrentSnapshot':
          return <Object?, Object?>{
            'state': 'protected',
            'message': 'ok',
            'anchorName': 'Fenix 7X',
            'prerequisites': <Object?>[],
            'activeProfileId': activeId.isEmpty ? null : activeId,
            'effectiveConfig': <Object?, Object?>{
              'graceSeconds': 3,
              'sensitivity': 'normal',
              'profileName': null,
            },
            'profiles': <Object?>[
              <Object?, Object?>{
                'id': 'home',
                'name': 'Home',
                'builtIn': true,
                'graceSeconds': 6,
                'sensitivity': 'low',
                'locked': false,
              },
              <Object?, Object?>{
                'id': 'maximum',
                'name': 'Maximum protection',
                'builtIn': true,
                'graceSeconds': 1,
                'sensitivity': 'high',
                'locked': true,
              },
            ],
            'autoProfiles': <Object?, Object?>{
              'enabled': false,
              'rules': <Object?>[],
              'overrideRemainingMs': 0,
            },
          };
        case 'getSettings':
          return <Object?, Object?>{
            'graceSeconds': 3,
            'sensitivity': 'normal',
            'alarmVolumePercent': 100,
          };
        case 'getRecentTelemetry':
        case 'getAvailableAnchors':
          return <Object?>[];
        default:
          calls.add(call);
          if (cancelNext) return false;
          if (call.method == 'selectProfile') {
            activeId = (call.arguments as Map)['id'] as String;
          }
          return true;
      }
    });
  });

  tearDown(() {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, null);
  });

  testWidgets('profiles list shows built-ins, the lock and selects via native',
      (tester) async {
    final controller = ProtectionController();
    await controller.initialize();
    await tester
        .pumpWidget(MaterialApp(home: ProfilesScreen(controller: controller)));
    await tester.pumpAndSettle();

    expect(find.text('Home'), findsOneWidget);
    expect(find.byIcon(Icons.lock_outline), findsOneWidget);
    expect(find.byKey(const Key('effectiveConfig')), findsOneWidget);

    await tester.tap(find.byKey(const Key('profile_home')));
    await tester.pumpAndSettle();
    expect(calls.single.method, 'selectProfile');
    expect((calls.single.arguments as Map)['id'], 'home');
  });

  testWidgets('automation switch is a native control call', (tester) async {
    final controller = ProtectionController();
    await controller.initialize();
    await tester
        .pumpWidget(MaterialApp(home: ProfilesScreen(controller: controller)));
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(
        find.byKey(const Key('autoProfilesSwitch')), 200,
        scrollable: find.byType(Scrollable).first);
    await tester.tap(find.byKey(const Key('autoProfilesSwitch')));
    await tester.pumpAndSettle();
    expect(calls.last.method, 'configureAutoProfiles');
    expect((calls.last.arguments as Map)['enabled'], true);
  });

  testWidgets('a cancelled authentication does not claim the settings saved',
      (tester) async {
    cancelNext = true;
    final controller = ProtectionController();
    await controller.initialize();
    await tester.pumpWidget(MaterialApp(
        home: Scaffold(body: SettingsScreen(controller: controller))));
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(find.text('Save settings'), 300,
        scrollable: find.byType(Scrollable).first);
    await tester.tap(find.text('Save settings'));
    await tester.pumpAndSettle();
    expect(calls.single.method, 'updateSettings');
    expect(find.text('Settings were not changed'), findsOneWidget);
    expect(find.text('Settings saved'), findsNothing);
  });

  test('settings model round-trips the new fields', () {
    final s = AppSettings.fromMap(<Object?, Object?>{
      'sensitivity': 'high',
      'falseAlarmReduction': true,
      'extensionMaxMs': 2000,
      'adaptiveSensitivity': true,
      'alarmVolumePercent': 60,
    });
    final m = s.toMap();
    expect(m['sensitivity'], 'high');
    expect(m['falseAlarmReduction'], true);
    expect(m['extensionMaxMs'], 2000);
    expect(m['adaptiveSensitivity'], true);
    expect(m['alarmVolumePercent'], 60);
    expect(AppSettings.defaults().alarmVolumePercent, 100);
  });

  test('snapshot exposes typed views of the raw native map', () {
    final snap = SentrySnapshot.fromMap(<Object?, Object?>{
      'state': 'protected',
      'signal': <Object?, Object?>{'capability': 'unavailable'},
      'profiles': <Object?>[
        <Object?, Object?>{'id': 'a'}
      ],
    });
    expect(snap.section('signal')['capability'], 'unavailable');
    expect(snap.section('missing'), isEmpty);
    expect(snap.list('profiles').single['id'], 'a');
    expect(snap.list('nope'), isEmpty);
  });
}
