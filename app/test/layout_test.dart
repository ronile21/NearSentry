import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_localizations/flutter_localizations.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:nearsentry/src/controllers/protection_controller.dart';
import 'package:nearsentry/src/l10n/tr.dart';
import 'package:nearsentry/src/l10n/translations.dart';
import 'package:nearsentry/src/screens/about_screen.dart';
import 'package:nearsentry/src/screens/dashboard_screen.dart';
import 'package:nearsentry/src/screens/diagnostics_screen.dart';
import 'package:nearsentry/src/screens/feature_screens.dart';
import 'package:nearsentry/src/screens/history_screen.dart';
import 'package:nearsentry/src/screens/link_screen.dart';
import 'package:nearsentry/src/screens/onboarding_screen.dart';
import 'package:nearsentry/src/screens/profiles_screen.dart';
import 'package:nearsentry/src/screens/settings_screen.dart';
import 'package:nearsentry/src/screens/setup_screen.dart';
import 'package:nearsentry/src/screens/tools_screen.dart';

/// Every screen, every language, on a small phone with enlarged text: nothing may overflow, and during an alarm
/// or a challenge the button that ends it must be reachable without scrolling.
void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel('nearsentry/control');
  var state = 'protected';

  setUp(() {
    state = 'protected';
    Translations.table = nearSentryTranslations;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(
            channel,
            (call) async => switch (call.method) {
                  'getCurrentSnapshot' => <Object?, Object?>{
                      'state': state,
                      'message': 'Monitoring is healthy',
                      'anchorName': 'Garmin Fenix 7X Sapphire Solar',
                      'observationAgeMs': 4000,
                      'watchSync': 'unconfirmed',
                      'challengeRemainingMs': 9000,
                      'prerequisites': [
                        {
                          'id': 'batteryOptimization',
                          'label': 'Battery optimization',
                          'ready': false,
                          'required': false,
                          'detail':
                              'Recommended: OEM battery policies can interrupt background monitoring'
                        }
                      ],
                      'link': {
                        'paired': true,
                        'pairing': {'phase': 'compare', 'code': '528354'}
                      },
                      'findWatch': {'phase': 'unconfirmed'},
                      'phoneLock': 'not_granted',
                      'locationPermission': 'no_permission',
                      'features': {'recordLocation': true},
                    },
                  'getSettings' => <Object?, Object?>{
                      'onboardingComplete': true,
                      'graceSeconds': 3,
                      'telemetryRetention': 250,
                    },
                  'queryIncidents' => [
                      {
                        'id': 'a',
                        'trigger': 'anchor_lost',
                        'stage': 'full',
                        'outcome': 'alarm_cleared',
                        'startedEpochSeconds': 1700000000,
                        'latitude': 32.0,
                        'longitude': 34.0,
                        'accuracyM': 5.0
                      }
                    ],
                  'queryJournal' => <Object?, Object?>{
                      'intact': true,
                      'types': ['config_changed_unrecorded', 'alarm'],
                      'entries': [
                        {
                          'seq': 1,
                          'epochSeconds': 1700000000,
                          'type': 'incident_end',
                          'detail': 'interrupted_by_restart'
                        }
                      ],
                    },
                  'queryDiagnostics' => <Object?, Object?>{
                      'checkedEpochSeconds': 1700000000,
                      'findings': [
                        {
                          'id': 'x',
                          'severity': 'high',
                          'title': 'Bluetooth is not ready',
                          'guidance': 'Bluetooth must be enabled',
                          'repair': 'open_bluetooth_settings'
                        }
                      ],
                      'checks': [
                        {
                          'id': 'signal',
                          'status': 'unsupported',
                          'reason': 'unavailable',
                          'failedRuns': 4
                        }
                      ],
                    },
                  'queryReliability' => <Object?, Object?>{
                      'window': {'historyFull': true}
                    },
                  'getRecentTelemetry' || 'getAvailableAnchors' => <Object?>[],
                  _ => true,
                });
  });

  final screens = <String, Widget Function(ProtectionController)>{
    'dashboard': (c) => Scaffold(body: DashboardScreen(controller: c)),
    'settings': (c) => Scaffold(body: SettingsScreen(controller: c)),
    'diagnostics': (c) => Scaffold(body: DiagnosticsScreen(controller: c)),
    'history': (c) => Scaffold(body: HistoryScreen(controller: c)),
    'tools': (c) => Scaffold(body: ToolsScreen(controller: c)),
    'setup': (c) => SetupScreen(controller: c, onDone: () async {}),
    'onboarding': (_) => OnboardingScreen(onContinue: () async {}),
    'about': (_) => const AboutScreen(),
    'link': (c) => LinkScreen(controller: c),
    'profiles': (c) => ProfilesScreen(controller: c),
    'effects': (c) => AlarmEffectsScreen(controller: c),
    'find': (c) => FindDevicesScreen(controller: c),
    'incidents': (c) => IncidentsScreen(controller: c),
    'journal': (c) => JournalScreen(controller: c),
    'self check': (c) => SelfCheckScreen(controller: c),
    'reliability': (c) => ReliabilityScreen(controller: c),
    'backup': (c) => BackupScreen(controller: c),
  };

  Future<void> show(WidgetTester tester, String language, Widget home) async {
    tester.view.physicalSize = const Size(360, 740);
    tester.view.devicePixelRatio = 1.0;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(MaterialApp(
      key: UniqueKey(),
      locale: Locale(language),
      supportedLocales: [
        for (final l in const ['en', 'he', 'ru', 'es', 'fr', 'de']) Locale(l)
      ],
      localizationsDelegates: const [
        GlobalMaterialLocalizations.delegate,
        GlobalWidgetsLocalizations.delegate,
        GlobalCupertinoLocalizations.delegate,
      ],
      builder: (context, child) => MediaQuery(
        data: MediaQuery.of(context)
            .copyWith(textScaler: const TextScaler.linear(1.3)),
        child: child!,
      ),
      home: home,
    ));
    await tester.pump(const Duration(seconds: 3));
    await tester.pump(const Duration(seconds: 1));
  }

  for (final language in const ['en', 'he', 'ru', 'es', 'fr', 'de']) {
    for (final entry in screens.entries) {
      testWidgets('${entry.key} fits a small phone in $language',
          (tester) async {
        final controller = ProtectionController();
        await controller.initialize();
        await show(tester, language, entry.value(controller));
        expect(tester.takeException(), isNull);
        // Scroll through the whole screen so that lazily built rows are laid out too.
        final list = find.byType(Scrollable);
        for (var i = 0; i < 6 && list.evaluate().isNotEmpty; i++) {
          await tester.drag(list.first, const Offset(0, -500),
              warnIfMissed: false);
          await tester.pump();
          expect(tester.takeException(), isNull);
        }
      });
    }

    for (final danger in const ['alarm', 'challenge', 'grace', 'flight']) {
      testWidgets('$danger: the main button needs no scrolling in $language',
          (tester) async {
        state = danger;
        final controller = ProtectionController();
        await controller.initialize();
        await show(tester, language,
            Scaffold(body: DashboardScreen(controller: controller)));
        final button = find.byWidgetPredicate((w) => w is FilledButton);
        expect(button.hitTestable(), findsWidgets);
        expect(tester.getRect(button.first).bottom, lessThan(740));
        expect(tester.takeException(), isNull);
      });
    }
  }
}
