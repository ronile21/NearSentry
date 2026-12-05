import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';

import '../models/sentry_models.dart';
import '../platform/sentry_bridge.dart';

class ProtectionController extends ChangeNotifier {
  ProtectionController({SentryBridge bridge = const SentryBridge()})
      : _bridge = bridge;

  final SentryBridge _bridge;
  StreamSubscription<Map<Object?, Object?>>? _subscription;

  SentrySnapshot snapshot = SentrySnapshot.empty();
  AppSettings settings = AppSettings.defaults();
  List<TelemetryEntry> telemetry = const <TelemetryEntry>[];
  List<TrustedAnchor> anchors = const <TrustedAnchor>[];
  bool loading = true;

  /// Fatal: the native runtime cannot be reached at all.
  String? error;

  /// Result of the last user action that the native side refused or that failed
  /// (for example a missing prerequisite or unavailable authentication). Never swallowed:
  /// the UI shows it until the next action succeeds.
  String? actionError;

  Future<void> initialize() async {
    loading = true;
    notifyListeners();
    try {
      settings = await _bridge.getSettings();
      snapshot = await _bridge.getSnapshot();
      telemetry = await _bridge.getTelemetry();
      anchors = await _bridge.getAvailableAnchors();
      await _subscription?.cancel();
      _subscription = _bridge.events.listen(
        _onNativeEvent,
        onError: (Object value) {
          error = 'Native event channel failed: $value';
          notifyListeners();
        },
      );
      error = null;
    } catch (exception) {
      error = 'Unable to reach the protection runtime: $exception';
    } finally {
      loading = false;
      notifyListeners();
    }
  }

  Future<void> _guard(String action, Future<void> Function() body) async {
    try {
      await body();
      actionError = null;
    } on PlatformException catch (exception) {
      actionError = exception.message ?? '$action failed (${exception.code})';
      notifyListeners();
      await refresh();
    } catch (exception) {
      actionError = '$action failed: $exception';
      notifyListeners();
    }
  }

  void dismissActionError() {
    if (actionError == null) return;
    actionError = null;
    notifyListeners();
  }

  Future<void> refresh() async {
    try {
      snapshot = await _bridge.getSnapshot();
      telemetry = await _bridge.getTelemetry();
      anchors = await _bridge.getAvailableAnchors();
      error = null;
    } catch (exception) {
      error = 'Refresh failed: $exception';
    }
    notifyListeners();
  }

  Future<void> completeOnboarding() async {
    settings = settings.copyWith(onboardingComplete: true);
    await _bridge.updateSettings(settings);
    notifyListeners();
  }

  /// Returns true when the settings were saved (false: cancelled authentication or refused).
  Future<bool> saveSettings(AppSettings next) async {
    var saved = false;
    await _guard('Saving settings', () async {
      saved = await _bridge.updateSettings(next);
      if (saved) settings = next;
      settings = await _bridge.getSettings();
      await refresh();
    });
    return saved;
  }

  Future<void> enrollAnchor(String id) =>
      _guard('Enrolling the trusted device', () async {
        await _bridge.enrollAnchor(id);
        await refresh();
      });

  /// Runs a generic native control call with the standard error surfacing.
  Future<bool> control(String label, String method,
      [Map<String, Object?> args = const <String, Object?>{}]) async {
    var applied = false;
    await _guard(label, () async {
      applied = await _bridge.control(method, args);
      settings = await _bridge.getSettings();
      await refresh();
    });
    return applied;
  }

  /// Read-only native query (lists, reports). Errors are surfaced like actions.
  Future<Object?> query(String label, String method,
      [Map<String, Object?> args = const <String, Object?>{}]) async {
    Object? value;
    await _guard(label, () async {
      value = await _bridge.query(method, args);
    });
    return value;
  }

  Future<void> pingWatch() => _guard('Ping watch', () async {
        await _bridge.pingWatch();
        await Future<void>.delayed(const Duration(milliseconds: 500));
        await refresh();
      });

  Future<void> testWatchAlarm() => _guard('Test watch alarm', () async {
        await _bridge.testWatchAlarm();
        await Future<void>.delayed(const Duration(milliseconds: 300));
        await refresh();
      });

  Future<void> stopWatchAlarm() => _guard('Stop watch alarm', () async {
        await _bridge.stopWatchAlarm();
        await Future<void>.delayed(const Duration(milliseconds: 300));
        await refresh();
      });

  Future<void> arm() => _guard('Arming', () async {
        await _bridge.arm();
        await refresh();
      });

  Future<void> disarm() => _guard('Disarming', () async {
        // Fingerprint/PIN is required by the native runtime; a cancelled prompt changes nothing.
        await _bridge.disarm();
        await refresh();
      });

  Future<void> requestDismissal() => _guard('Alarm dismissal', () async {
        final dismissed = await _bridge.requestAuthenticatedDismissal();
        if (dismissed) {
          await refresh();
        }
      });

  /// Owner declares flight/sleep mode (fingerprint/PIN). Separation is NOT monitored afterwards.
  Future<void> declareFlightMode() => _guard('Flight mode', () async {
        await _bridge.declareFlightMode();
        await refresh();
      });

  /// Owner answers the "is it you?" challenge (fingerprint/PIN).
  Future<void> confirmChallenge() => _guard('Confirmation', () async {
        await _bridge.confirmChallenge();
        await refresh();
      });

  Future<void> endFlightMode() => _guard('Ending flight mode', () async {
        await _bridge.endFlightMode();
        await refresh();
      });

  Future<void> prerequisiteAction(String id) =>
      _guard('Prerequisite action', () async {
        await _bridge.requestPrerequisiteAction(id);
        await Future<void>.delayed(const Duration(milliseconds: 300));
        await refresh();
      });

  Future<void> simulate(String action) => _guard('Simulation', () async {
        await _bridge.simulate(action);
        await refresh();
      });

  void _onNativeEvent(Map<Object?, Object?> event) {
    final type = event['type']?.toString();
    if (type == 'snapshot' && event['payload'] is Map) {
      snapshot =
          SentrySnapshot.fromMap(event['payload'] as Map<Object?, Object?>);
      notifyListeners();
      return;
    }
    if (type == 'telemetry') {
      refresh();
    }
  }

  @override
  void dispose() {
    _subscription?.cancel();
    super.dispose();
  }
}
