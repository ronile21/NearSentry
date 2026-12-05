enum ProtectionState {
  disarmed,
  arming,
  protected,
  grace,
  alarm,
  degraded,

  /// Radio loss while armed: the owner must authenticate in time or ALARM follows (ADR-0016).
  challenge,

  /// Owner-declared, authenticated flight/sleep mode: link loss is intentionally not monitored.
  flight,
}
