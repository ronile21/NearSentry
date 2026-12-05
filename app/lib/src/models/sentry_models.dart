import 'package:nearsentry_domain/nearsentry_domain.dart';

ProtectionState protectionStateFromWire(Object? value) {
  final name = value?.toString().toLowerCase();
  return ProtectionState.values.firstWhere(
    (state) => state.name == name,
    orElse: () => ProtectionState.degraded,
  );
}

class Prerequisite {
  const Prerequisite({
    required this.id,
    required this.label,
    required this.ready,
    required this.required,
    required this.detail,
  });

  final String id;
  final String label;
  final bool ready;
  final bool required;
  final String detail;

  factory Prerequisite.fromMap(Map<Object?, Object?> map) {
    return Prerequisite(
      id: map['id']?.toString() ?? 'unknown',
      label: map['label']?.toString() ?? 'Unknown',
      ready: map['ready'] == true,
      required: map['required'] != false,
      detail: map['detail']?.toString() ?? '',
    );
  }
}

class SentrySnapshot {
  const SentrySnapshot({
    required this.state,
    required this.serviceHealthy,
    required this.anchorName,
    required this.anchorStatus,
    required this.simulationMode,
    required this.runtimeGeneration,
    required this.watchAppStatus,
    required this.watchLastCommand,
    required this.watchLastAck,
    required this.watchTransportTrace,
    required this.watchSync,
    required this.degradedReason,
    required this.message,
    required this.graceRemainingMs,
    required this.prerequisites,
    this.challengeRemainingMs,
    this.flightStartedEpochSeconds,
    this.airplaneMode = false,
    this.alarmClearPolicy = AlarmClearPolicy.requireAuth,
    this.raw = const <Object?, Object?>{},
  });

  /// Everything the native runtime published (features added after 0.1.0.1 read typed views of it).
  final Map<Object?, Object?> raw;

  final ProtectionState state;
  final bool serviceHealthy;
  final String? anchorName;
  final String anchorStatus;
  final bool simulationMode;
  final int runtimeGeneration;
  final String watchAppStatus;
  final String watchLastCommand;
  final String watchLastAck;
  final String watchTransportTrace;

  /// idle | pending | confirmed | unconfirmed (phone -> watch state delivery).
  final String watchSync;

  /// Why monitoring is degraded; null unless the state is degraded.
  final String? degradedReason;
  final String message;
  final int? graceRemainingMs;
  final List<Prerequisite> prerequisites;

  /// Time left to answer the "is it you?" challenge (state challenge), else null.
  final int? challengeRemainingMs;

  /// When the owner declared flight mode (state flight), else null.
  final int? flightStartedEpochSeconds;

  /// Android airplane mode is on (context for radio loss).
  final bool airplaneMode;

  /// What clears a real alarm (D-2); see [AlarmClearPolicy].
  final String alarmClearPolicy;

  bool get requiredPrerequisitesReady =>
      prerequisites.where((item) => item.required).every((item) => item.ready);

  factory SentrySnapshot.empty() => const SentrySnapshot(
        state: ProtectionState.disarmed,
        serviceHealthy: false,
        anchorName: null,
        anchorStatus: 'unknown',
        simulationMode: false,
        runtimeGeneration: 0,
        watchAppStatus: 'not_checked',
        watchLastCommand: 'none',
        watchLastAck: 'none',
        watchTransportTrace: 'none',
        watchSync: 'idle',
        degradedReason: null,
        message: 'Initializing protection runtime…',
        graceRemainingMs: null,
        prerequisites: <Prerequisite>[],
      );

  factory SentrySnapshot.fromMap(Map<Object?, Object?> map) {
    final rawPrerequisites = map['prerequisites'];
    return SentrySnapshot(
      state: protectionStateFromWire(map['state']),
      serviceHealthy: map['serviceHealthy'] == true,
      anchorName: map['anchorName']?.toString(),
      anchorStatus: map['anchorStatus']?.toString() ?? 'unknown',
      simulationMode: map['simulationMode'] == true,
      runtimeGeneration: (map['runtimeGeneration'] as num?)?.toInt() ?? 0,
      watchAppStatus: map['watchAppStatus']?.toString() ?? 'not_checked',
      watchLastCommand: map['watchLastCommand']?.toString() ?? 'none',
      watchLastAck: map['watchLastAck']?.toString() ?? 'none',
      watchTransportTrace: map['watchTransportTrace']?.toString() ?? 'none',
      watchSync: map['watchSync']?.toString() ?? 'idle',
      degradedReason: map['degradedReason']?.toString(),
      message: map['message']?.toString() ?? '',
      graceRemainingMs: (map['graceRemainingMs'] as num?)?.toInt(),
      prerequisites: rawPrerequisites is List
          ? rawPrerequisites
              .whereType<Map>()
              .map((item) => Prerequisite.fromMap(item))
              .toList(growable: false)
          : const <Prerequisite>[],
      challengeRemainingMs: (map['challengeRemainingMs'] as num?)?.toInt(),
      flightStartedEpochSeconds:
          (map['flightStartedEpochSeconds'] as num?)?.toInt(),
      airplaneMode: map['airplaneMode'] == true,
      alarmClearPolicy: AlarmClearPolicy.normalize(
        map['alarmClearPolicy']?.toString(),
      ),
      raw: map,
    );
  }

  /// Nested map published by the native runtime, or empty.
  Map<Object?, Object?> section(String key) {
    final value = raw[key];
    return value is Map ? value : const <Object?, Object?>{};
  }

  List<Map<Object?, Object?>> list(String key) {
    final value = raw[key];
    return value is List
        ? value.whereType<Map>().cast<Map<Object?, Object?>>().toList()
        : const <Map<Object?, Object?>>[];
  }
}

class TelemetryEntry {
  const TelemetryEntry({
    required this.id,
    required this.wallTime,
    required this.previous,
    required this.current,
    required this.trigger,
    required this.source,
    required this.detail,
    this.rssi,
  });

  final String id;
  final DateTime wallTime;
  final String previous;
  final String current;
  final String trigger;
  final String source;
  final String detail;
  final int? rssi;

  factory TelemetryEntry.fromMap(Map<Object?, Object?> map) {
    return TelemetryEntry(
      id: map['eventId']?.toString() ?? '',
      wallTime: DateTime.tryParse(map['wallTimestamp']?.toString() ?? '') ??
          DateTime.fromMillisecondsSinceEpoch(0),
      previous: map['previousState']?.toString() ?? 'unknown',
      current: map['nextState']?.toString() ?? 'unknown',
      trigger: map['trigger']?.toString() ?? 'unknown',
      source: map['source']?.toString() ?? 'unknown',
      detail: map['detail']?.toString() ?? '',
      rssi: (map['rssi'] as num?)?.toInt(),
    );
  }
}

class TrustedAnchor {
  const TrustedAnchor({
    required this.id,
    required this.name,
    required this.status,
  });

  final String id;
  final String name;
  final String status;

  factory TrustedAnchor.fromMap(Map<Object?, Object?> map) {
    return TrustedAnchor(
      id: map['id']?.toString() ?? '',
      name: map['name']?.toString() ?? 'Garmin device',
      status: map['status']?.toString() ?? 'unknown',
    );
  }
}

/// D-2 (ADR-0016): what clears a real alarm.
abstract final class AlarmClearPolicy {
  /// Only fingerprint/PIN dismisses a real alarm, even if the trusted device returns (default).
  static const String requireAuth = 'require_auth';

  /// The returning trusted device clears a real alarm (0.0.0.1 behaviour).
  static const String autoClear = 'auto_clear';

  static String normalize(String? value) =>
      value == autoClear ? autoClear : requireAuth;
}

class AppSettings {
  const AppSettings({
    required this.onboardingComplete,
    required this.graceSeconds,
    required this.soundEnabled,
    required this.vibrationEnabled,
    required this.telemetryRetention,
    required this.simulationMode,
    this.alarmClearPolicy = AlarmClearPolicy.requireAuth,
    this.sensitivity = 'normal',
    this.falseAlarmReduction = false,
    this.extensionMaxMs = 3000,
    this.adaptiveSensitivity = false,
    this.alarmVolumePercent = 100,
  });

  final bool onboardingComplete;
  final int graceSeconds;
  final bool soundEnabled;
  final bool vibrationEnabled;
  final int telemetryRetention;
  final bool simulationMode;
  final String alarmClearPolicy;

  /// low | normal | high (0.1.0.8).
  final String sensitivity;
  final bool falseAlarmReduction;
  final int extensionMaxMs;
  final bool adaptiveSensitivity;
  final int alarmVolumePercent;

  AppSettings copyWith({
    bool? onboardingComplete,
    int? graceSeconds,
    bool? soundEnabled,
    bool? vibrationEnabled,
    int? telemetryRetention,
    bool? simulationMode,
    String? alarmClearPolicy,
    String? sensitivity,
    bool? falseAlarmReduction,
    int? extensionMaxMs,
    bool? adaptiveSensitivity,
    int? alarmVolumePercent,
  }) =>
      AppSettings(
        onboardingComplete: onboardingComplete ?? this.onboardingComplete,
        graceSeconds: graceSeconds ?? this.graceSeconds,
        soundEnabled: soundEnabled ?? this.soundEnabled,
        vibrationEnabled: vibrationEnabled ?? this.vibrationEnabled,
        telemetryRetention: telemetryRetention ?? this.telemetryRetention,
        simulationMode: simulationMode ?? this.simulationMode,
        alarmClearPolicy: alarmClearPolicy ?? this.alarmClearPolicy,
        sensitivity: sensitivity ?? this.sensitivity,
        falseAlarmReduction: falseAlarmReduction ?? this.falseAlarmReduction,
        extensionMaxMs: extensionMaxMs ?? this.extensionMaxMs,
        adaptiveSensitivity: adaptiveSensitivity ?? this.adaptiveSensitivity,
        alarmVolumePercent: alarmVolumePercent ?? this.alarmVolumePercent,
      );

  factory AppSettings.defaults() => const AppSettings(
        onboardingComplete: false,
        graceSeconds: 3,
        soundEnabled: true,
        vibrationEnabled: true,
        telemetryRetention: 250,
        simulationMode: false,
      );

  factory AppSettings.fromMap(Map<Object?, Object?> map) {
    return AppSettings(
      onboardingComplete: map['onboardingComplete'] == true,
      graceSeconds: (map['graceSeconds'] as num?)?.toInt() ?? 3,
      soundEnabled: map['soundEnabled'] != false,
      vibrationEnabled: map['vibrationEnabled'] != false,
      telemetryRetention: (map['telemetryRetention'] as num?)?.toInt() ?? 250,
      simulationMode: map['simulationMode'] == true,
      alarmClearPolicy:
          AlarmClearPolicy.normalize(map['alarmClearPolicy']?.toString()),
      sensitivity: map['sensitivity']?.toString() ?? 'normal',
      falseAlarmReduction: map['falseAlarmReduction'] == true,
      extensionMaxMs: (map['extensionMaxMs'] as num?)?.toInt() ?? 3000,
      adaptiveSensitivity: map['adaptiveSensitivity'] == true,
      alarmVolumePercent: (map['alarmVolumePercent'] as num?)?.toInt() ?? 100,
    );
  }

  Map<String, Object> toMap() => <String, Object>{
        'onboardingComplete': onboardingComplete,
        'graceSeconds': graceSeconds,
        'soundEnabled': soundEnabled,
        'vibrationEnabled': vibrationEnabled,
        'telemetryRetention': telemetryRetention,
        'simulationMode': simulationMode,
        'alarmClearPolicy': alarmClearPolicy,
        'sensitivity': sensitivity,
        'falseAlarmReduction': falseAlarmReduction,
        'extensionMaxMs': extensionMaxMs,
        'adaptiveSensitivity': adaptiveSensitivity,
        'alarmVolumePercent': alarmVolumePercent,
      };
}
