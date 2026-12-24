import 'package:flutter/material.dart';
import 'package:flutter_localizations/flutter_localizations.dart';
import 'package:nearsentry_domain/nearsentry_domain.dart';

import 'app_info.dart';
import 'controllers/protection_controller.dart';
import 'l10n/codes.dart';
import 'l10n/translations.dart';
import 'l10n/tr.dart';
import 'screens/dashboard_screen.dart';
import 'screens/diagnostics_screen.dart';
import 'screens/history_screen.dart';
import 'screens/onboarding_screen.dart';
import 'screens/settings_screen.dart';
import 'screens/setup_screen.dart';
import 'screens/tools_screen.dart';
import 'theme/app_theme.dart';

class NearSentryApp extends StatefulWidget {
  const NearSentryApp({super.key});

  @override
  State<NearSentryApp> createState() => _NearSentryAppState();
}

class _NearSentryAppState extends State<NearSentryApp> {
  final ProtectionController _controller = ProtectionController();

  @override
  void initState() {
    super.initState();
    Translations.table = nearSentryTranslations;
    _controller.initialize();
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: _controller,
      builder: (context, _) => _buildApp(context),
    );
  }

  /// 0.1.0.43: the owner's language choice lives in the native layer; "system" follows the phone.
  Locale? _locale() {
    final code = _controller.snapshot.raw['language']?.toString();
    if (code == null || code == 'system' || code.isEmpty) return null;
    return Locale(code);
  }

  Widget _buildApp(BuildContext context) {
    return MaterialApp(
      locale: _locale(),
      supportedLocales: const <Locale>[
        Locale('en'),
        Locale('he'),
        Locale('ru'),
        Locale('es'),
        Locale('fr'),
        Locale('de'),
      ],
      localizationsDelegates: const <LocalizationsDelegate<dynamic>>[
        GlobalMaterialLocalizations.delegate,
        GlobalWidgetsLocalizations.delegate,
        GlobalCupertinoLocalizations.delegate,
      ],
      title: AppInfo.displayName,
      debugShowCheckedModeBanner: false,
      theme: NearSentryTheme.light(),
      darkTheme: NearSentryTheme.dark(),
      themeMode: ThemeMode.system,
      home: ListenableBuilder(
        listenable: _controller,
        builder: (context, _) {
          if (_controller.loading) {
            return const Scaffold(
              body: Center(child: CircularProgressIndicator()),
            );
          }
          if (_controller.error != null) {
            return Scaffold(
              appBar: AppBar(title: const Text('NearSentry')),
              body: Center(
                child: Padding(
                  padding: const EdgeInsets.all(28),
                  child: Column(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      const Icon(Icons.error_outline, size: 56),
                      const SizedBox(height: 18),
                      Text(
                        tr(context, 'Protection is unavailable'),
                        style: Theme.of(context).textTheme.headlineSmall,
                        textAlign: TextAlign.center,
                      ),
                      const SizedBox(height: 12),
                      Text(
                        nativeText(context, _controller.error!),
                        textAlign: TextAlign.center,
                      ),
                      const SizedBox(height: 20),
                      FilledButton.icon(
                        onPressed: _controller.initialize,
                        icon: const Icon(Icons.refresh),
                        label: Text(tr(context, 'Try again')),
                      ),
                    ],
                  ),
                ),
              ),
            );
          }
          if (!_controller.settings.onboardingComplete) {
            return OnboardingScreen(
              onContinue: _controller.completeOnboarding,
            );
          }
          if (_controller.snapshot.anchorName == null ||
              !_controller.snapshot.requiredPrerequisitesReady) {
            return SetupScreen(
              controller: _controller,
              onDone: _controller.refresh,
            );
          }
          return _HomeShell(controller: _controller);
        },
      ),
    );
  }
}

class _HomeShell extends StatefulWidget {
  const _HomeShell({required this.controller});

  final ProtectionController controller;

  @override
  State<_HomeShell> createState() => _HomeShellState();
}

class _HomeShellState extends State<_HomeShell> {
  int index = 0;

  @override
  Widget build(BuildContext context) {
    final alarm = widget.controller.snapshot.state == ProtectionState.alarm;
    if (alarm) {
      return Scaffold(
        appBar: AppBar(title: Text(tr(context, 'NearSentry alarm'))),
        body: DashboardScreen(controller: widget.controller),
      );
    }

    final pages = <Widget>[
      DashboardScreen(controller: widget.controller),
      HistoryScreen(controller: widget.controller),
      ToolsScreen(controller: widget.controller),
      SettingsScreen(controller: widget.controller),
      DiagnosticsScreen(controller: widget.controller),
    ];
    final titles = <String>[
      AppInfo.displayName,
      tr(context, 'Event history'),
      tr(context, 'Tools'),
      tr(context, 'Settings'),
      tr(context, 'Diagnostics'),
    ];

    return Scaffold(
      appBar: AppBar(
        title: index == 0
            ? Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                mainAxisSize: MainAxisSize.min,
                children: [
                  Text(titles[index]),
                  const Text(
                    'v${AppInfo.version}',
                    style: TextStyle(fontSize: 11, fontWeight: FontWeight.w400),
                  ),
                ],
              )
            : Text(titles[index]),
        actions: [
          IconButton(
            tooltip: tr(context, 'Refresh'),
            onPressed: widget.controller.refresh,
            icon: const Icon(Icons.refresh),
          ),
        ],
      ),
      body: pages[index],
      bottomNavigationBar: NavigationBar(
        selectedIndex: index,
        onDestinationSelected: (value) => setState(() => index = value),
        destinations: [
          NavigationDestination(
            icon: const Icon(Icons.shield_outlined),
            selectedIcon: const Icon(Icons.shield),
            label: tr(context, 'Protection'),
          ),
          NavigationDestination(
            icon: const Icon(Icons.history),
            label: tr(context, 'History'),
          ),
          NavigationDestination(
            icon: const Icon(Icons.apps),
            label: tr(context, 'Tools'),
          ),
          NavigationDestination(
            icon: const Icon(Icons.settings_outlined),
            label: tr(context, 'Settings'),
          ),
          NavigationDestination(
            icon: const Icon(Icons.monitor_heart_outlined),
            label: tr(context, 'Diagnostics'),
          ),
        ],
      ),
    );
  }
}
