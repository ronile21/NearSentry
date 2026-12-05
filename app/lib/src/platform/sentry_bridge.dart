import 'dart:async';

import 'package:flutter/services.dart';

import '../models/sentry_models.dart';

class SentryBridge {
  const SentryBridge();

  static const MethodChannel _methods = MethodChannel('nearsentry/control');
  static const EventChannel _events = EventChannel('nearsentry/events');

  Stream<Map<Object?, Object?>> get events => _events
      .receiveBroadcastStream()
      .where((event) => event is Map)
      .cast<Map<Object?, Object?>>();

  Future<SentrySnapshot> getSnapshot() async {
    final result = await _methods.invokeMethod<Map<Object?, Object?>>(
      'getCurrentSnapshot',
    );
    return SentrySnapshot.fromMap(result ?? const <Object?, Object?>{});
  }

  Future<AppSettings> getSettings() async {
    final result = await _methods.invokeMethod<Map<Object?, Object?>>(
      'getSettings',
    );
    return AppSettings.fromMap(result ?? const <Object?, Object?>{});
  }

  Future<List<TelemetryEntry>> getTelemetry() async {
    final result =
        await _methods.invokeMethod<List<Object?>>('getRecentTelemetry');
    return (result ?? const <Object?>[])
        .whereType<Map>()
        .map((item) => TelemetryEntry.fromMap(item))
        .toList(growable: false);
  }

  Future<List<TrustedAnchor>> getAvailableAnchors() async {
    final result =
        await _methods.invokeMethod<List<Object?>>('getAvailableAnchors');
    return (result ?? const <Object?>[])
        .whereType<Map>()
        .map((item) => TrustedAnchor.fromMap(item))
        .toList(growable: false);
  }

  /// Generic control call (everything added after 0.1.0.1). Returns false when the owner cancelled
  /// the fingerprint/PIN prompt that the native side required; throws [PlatformException] when the
  /// native side refused (validation, authentication failure, unavailable capability).
  Future<bool> control(String method,
      [Map<String, Object?> args = const <String, Object?>{}]) async {
    final result = await _methods.invokeMethod<Object?>(method, args);
    return result != false;
  }

  Future<Object?> query(String method,
          [Map<String, Object?> args = const <String, Object?>{}]) =>
      _methods.invokeMethod<Object?>(method, args);

  Future<bool> enrollAnchor(String id) =>
      control('enrollAnchor', <String, Object?>{'id': id});

  Future<void> pingWatch() => _methods.invokeMethod<void>('pingWatch');

  Future<void> testWatchAlarm() =>
      _methods.invokeMethod<void>('testWatchAlarm');

  Future<void> stopWatchAlarm() =>
      _methods.invokeMethod<void>('stopWatchAlarm');

  Future<void> arm() => _methods.invokeMethod<void>('arm');

  /// Switching protection off needs fingerprint/PIN; false means the owner cancelled.
  Future<bool> disarm() => control('disarm');

  Future<bool> requestAuthenticatedDismissal() async {
    return await _methods.invokeMethod<bool>('requestAuthenticatedDismissal') ??
        false;
  }

  /// Authenticates (fingerprint/PIN) and declares flight/sleep mode. Returns false if cancelled.
  Future<bool> declareFlightMode() async {
    return await _methods.invokeMethod<bool>('declareFlightMode') ?? false;
  }

  /// Authenticates (fingerprint/PIN) in answer to the "is it you?" challenge.
  Future<bool> confirmChallenge() async {
    return await _methods.invokeMethod<bool>('confirmChallenge') ?? false;
  }

  Future<void> endFlightMode() => _methods.invokeMethod<void>('endFlightMode');

  /// Weakening changes need fingerprint/PIN; false means the owner cancelled and nothing changed.
  Future<bool> updateSettings(AppSettings settings) =>
      control('updateSettings', settings.toMap());

  Future<void> requestPrerequisiteAction(String id) =>
      _methods.invokeMethod<void>(
        'requestPrerequisiteAction',
        <String, Object>{'id': id},
      );

  Future<void> simulate(String action) => _methods.invokeMethod<void>(
        'simulate',
        <String, Object>{'action': action},
      );
}
