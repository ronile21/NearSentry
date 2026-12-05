final class ProtectionPolicy {
  const ProtectionPolicy({
    this.gracePeriod = const Duration(seconds: 3),
    this.autoClearAlarmOnRecovery = false,
  });

  final Duration gracePeriod;

  /// D-2 (ADR-0016). false (default): an alarm persists until authenticated dismissal even if the
  /// trusted device returns. true: the returning anchor clears the alarm (0.0.0.1 behaviour).
  final bool autoClearAlarmOnRecovery;
}
