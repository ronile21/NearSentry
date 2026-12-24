import 'package:flutter/widgets.dart';

import 'tr.dart';

/// Texts for the short codes that the native layer reports. Codes stay stable for logs and tests;
/// the owner reads these. An unknown code is shown as it is, never hidden.
const Map<String, String> codeTexts = <String, String>{
  // incidents
  'anchor_lost': 'The watch connection was lost',
  'recovered': 'The watch came back in time',
  'alarm_cleared': 'The watch came back during the alarm',
  'dismissed': 'Stopped by the owner',
  'ended_degraded': 'Ended because monitoring failed',
  'ended_challenge': 'Ended with an "is it you?" question',
  'ended_flight': 'Ended with flight mode',
  'interrupted_by_restart': 'Interrupted by a restart',
  'none': 'None',
  'warning': 'Waiting for the watch',
  'elevated': 'Early alert',
  'full': 'Full alarm',
  'false_alarm': 'False alarm',
  'real': 'Real event',
  // levels
  'low': 'Low',
  'normal': 'Normal',
  'medium': 'Medium',
  'high': 'High',
  'critical': 'Critical',
  // self check
  'healthy': 'Healthy',
  'degraded': 'Degraded',
  'unavailable': 'Unavailable',
  'unsupported': 'Not supported on this phone',
  'unknown': 'Unknown',
  'bluetoothPermission': 'Nearby device permission',
  'bluetoothEnabled': 'Bluetooth',
  'notificationPermission': 'Notifications',
  'batteryOptimization': 'Battery optimization',
  'fullScreenIntent': 'Full-screen alarm',
  'enrollment': 'Trusted watch',
  'service': 'Monitoring service',
  'monitor': 'Watch monitoring',
  'watch_app': 'Watch app',
  'watch_sync': 'Watch in step with the phone',
  'link_auth': 'Secure watch link',
  'storage': 'Storage',
  'journal': 'Security journal',
  'signal': 'Signal strength',
  'motion': 'Motion',
  'location': 'Location',
  // journal
  'grace': 'Watch lost',
  'stage': 'Alarm stage',
  'alarm': 'Alarm',
  'phone_lock': 'Phone lock',
  'incident_end': 'Incident ended',
  'state': 'State',
  'find_phone': 'Find my phone',
  'find_watch': 'Find my watch',
  'tamper': 'Tamper finding',
  'settings': 'Settings',
  'features': 'Alarm and effects',
  'data': 'Stored data',
  'transport': 'Watch link',
  'backup': 'Backup',
  'profile': 'Profile',
  'rule': 'Automatic rule',
  'anchor': 'Trusted watch',
  'arm': 'Protection on',
  'disarm': 'Protection off',
  'auth': 'Owner confirmed',
  // tamper findings
  'journal_broken': 'The security journal was modified',
  'clock_changed': 'The phone clock jumped',
  'config_changed_unrecorded': 'Settings changed outside the app',
  'unclean_stop': 'Monitoring stopped unexpectedly',
  'prerequisite_lost': 'A required permission was removed',
  // watch synchronization and early warnings
  'idle': 'Nothing sent yet',
  'pending': 'Waiting for the watch',
  'confirmed': 'Confirmed by the watch',
  'unconfirmed': 'Not confirmed by the watch',
  'signal_poor': 'Weak signal',
  'signal_weakening': 'Signal is getting weaker',
  'link_unstable': 'Unstable connection',
  // pairing results
  'timeout': 'No answer in time',
  'cancelled': 'Cancelled',
  'bad_reply': 'The watch sent an invalid answer',
  'bad_proof': 'The watch could not prove that it has the same key',
  'secure_storage': 'The phone could not store the key securely',
  'protection_started': 'Protection was switched on',
  'watch_refused': 'Refused on the watch',
  'watch_timeout': 'Nobody confirmed on the watch in time',
  'watch_bad_commitment': 'The watch detected a manipulated message',
  'watch_bad_proof': 'The watch detected a manipulated message',
  'watch_watch_error': 'The watch reported an error',
  // refusals
  'phone_lock_not_available': 'Grant the phone lock permission first',
  'passphrase_too_short': 'The passphrase needs at least 10 characters.',
  'not_a_backup': 'This text is not a NearSentry backup',
  'unsupported_format': 'This backup was made by a different version',
  'wrong_passphrase_or_corrupt':
      'Wrong passphrase, or the backup text is damaged',
  'write_failed_rolled_back':
      'The phone could not save the backup. Nothing was changed.',
  // backup preview fields
  'graceSeconds': 'Grace',
  'soundEnabled': 'Alarm sound',
  'vibrationEnabled': 'Alarm vibration',
  'alarmClearPolicy': 'When the watch comes back after an alarm',
  'sensitivity': 'Sensitivity',
  'falseAlarmReduction': 'Reduce false alarms',
  'extensionMaxMs': 'Maximum extra time (ms)',
  'adaptiveSensitivity': 'Learn from my environment',
  'alarmVolumePercent': 'Alarm volume (%)',
  'require_auth': 'Keep alarming until I authenticate',
  'auto_clear': 'Stop the alarm automatically',
  'elevatedStage': 'Early alert before the alarm',
  'watchAlert': 'Vibrate on the watch',
  'watchSound': 'Sound on the watch',
  'flashEnabled': 'Flash the camera light',
  'silentMode': 'Silent mode (watch only)',
  'phoneLockOnTheft': 'Lock the phone when a theft alarm starts',
  'bidirectional': 'Protect the phone from the watch side too',
  'findPhone': 'Let the watch ring the phone',
  'recordLocation': 'Remember where each incident happened',
  'profiles': 'Protection profiles',
  'rules': 'Automatic selection',
  'language': 'Language',
  'true': 'On',
  'false': 'Off',
  'current': 'Current',
};

String codeText(BuildContext context, Object? code) {
  final text = codeTexts['$code'];
  return text == null ? '$code' : tr(context, text);
}

const Map<String, String> _stateTexts = <String, String>{
  'disarmed': 'Protection off',
  'arming': 'Arming…',
  'protected': 'Protected',
  'grace': 'Watch lost',
  'alarm': 'ALARM',
  'degraded': 'Protection degraded',
  'challenge': 'Is it you?',
  'flight': 'Flight mode',
};

/// Protection state as text for history lists.
String stateText(BuildContext context, String state) =>
    tr(context, _stateTexts[state] ?? state);

final RegExp _withDetail = RegExp(r'^(.*?)(?:: | \()([\w, :]+)\)?$');

/// Translates a sentence written by the native layer. Every such sentence is a key of the table (enforced by
/// `l10n_test.dart`); one that ends with a code ("... (bluetooth_off)", "...: bluetoothEnabled") keeps the code.
String nativeText(BuildContext context, String text) {
  if (codeTexts.containsKey(text)) return codeText(context, text);
  final whole = tr(context, text);
  if (whole != text) return whole;
  const notReady = ' is not ready';
  if (text.endsWith(notReady)) {
    return tr(context, '{name} is not ready', {
      'name':
          nativeText(context, text.substring(0, text.length - notReady.length)),
    });
  }
  final match = _withDetail.firstMatch(text);
  if (match == null) return text;
  final base = match.group(1)!;
  final translated = tr(context, base);
  if (translated == base) return text;
  return '$translated (${match.group(2)!.split(RegExp(r'[,:] ?')).map((c) => codeText(context, c)).join(', ')})';
}

/// Local date and time without a locale package.
String localTime(num epochSeconds) {
  final t = DateTime.fromMillisecondsSinceEpoch(epochSeconds.toInt() * 1000);
  String two(int n) => n.toString().padLeft(2, '0');
  return '${t.year}-${two(t.month)}-${two(t.day)} ${two(t.hour)}:${two(t.minute)}';
}
