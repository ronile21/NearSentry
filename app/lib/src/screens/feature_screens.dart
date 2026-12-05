import 'dart:math' as math;

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../controllers/protection_controller.dart';
import '../l10n/tr.dart';

/// Read-only helper: boolean feature switch from the native snapshot.
bool _flag(Map<Object?, Object?> features, String key, bool fallback) =>
    features[key] is bool ? features[key] as bool : fallback;

String _fmtDuration(BuildContext context, num ms) {
  final seconds = (ms / 1000).round();
  if (seconds < 120) return tr(context, '{n} s', {'n': seconds});
  final minutes = (seconds / 60).round();
  if (minutes < 120) return tr(context, '{n} min', {'n': minutes});
  return tr(context, '{n} h', {'n': (minutes / 60).toStringAsFixed(1)});
}

/// 0.1.0.12 stages, 0.1.0.13 independent effects, 0.1.0.14 silent mode, 0.1.0.18 phone lock,
/// 0.1.0.32 bidirectional protection, 0.1.0.33 find phone, 0.1.0.35 location recording.
class AlarmEffectsScreen extends StatelessWidget {
  const AlarmEffectsScreen({super.key, required this.controller});

  final ProtectionController controller;

  Future<void> _set(String key, bool value) =>
      controller.control('Feature switch', 'updateFeatures', {key: value});

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: controller,
      builder: (context, _) {
        final snap = controller.snapshot;
        final f = snap.section('features');
        final plan = snap.section('effectPlan');
        final lock = '${snap.raw['phoneLock'] ?? 'unavailable'}';
        Widget sw(String key, String title, String subtitle, bool fallback) =>
            SwitchListTile(
              key: Key('feature_$key'),
              title: Text(tr(context, title)),
              subtitle: Text(tr(context, subtitle)),
              value: _flag(f, key, fallback),
              onChanged: (value) => _set(key, value),
            );
        return Scaffold(
          appBar: AppBar(title: Text(tr(context, 'Alarm and effects'))),
          body: ListView(
            padding: const EdgeInsets.all(12),
            children: [
              if (controller.actionError != null)
                Card(
                  color: Theme.of(context).colorScheme.errorContainer,
                  child: ListTile(
                    key: const Key('featureError'),
                    leading: const Icon(Icons.error_outline),
                    title: Text(controller.actionError!),
                  ),
                ),
              _section(context, 'Alarm stages'),
              sw(
                  'elevatedStage',
                  'Early alert before the alarm',
                  'At half of the grace the phone and watch alert you. The alarm time does not change.',
                  true),
              _section(context, 'Effects'),
              sw('watchAlert', 'Alert on the watch',
                  'The watch vibrates and beeps by itself.', true),
              sw('flashEnabled', 'Flash the camera light',
                  'Blinks the flashlight while the alarm runs.', false),
              sw(
                  'silentMode',
                  'Silent mode (watch only)',
                  'The phone stays quiet while the watch alerts. Falls back to sound when the watch cannot be relied on. Needs authentication to switch on.',
                  false),
              Padding(
                padding: const EdgeInsets.symmetric(vertical: 8),
                child: OutlinedButton.icon(
                  key: const Key('previewEffects'),
                  icon: const Icon(Icons.play_circle_outline),
                  label: Text(tr(context,
                      'Preview effects (3 s, only while protection is off)')),
                  onPressed: () =>
                      controller.control('Preview', 'previewEffects'),
                ),
              ),
              if (plan.isNotEmpty)
                Card(
                  child: ListTile(
                    key: const Key('lastPlan'),
                    title: Text(tr(context, 'Last alarm plan')),
                    subtitle: Text(
                        '${plan['stage']}: sound ${plan['phoneSound']}, vibration ${plan['phoneVibration']}, flash ${plan['phoneFlash']}, watch ${plan['watchAlert']}\n${plan['notes']}'),
                  ),
                ),
              _section(context, 'Watch and phone'),
              sw('bidirectional', 'Protect the phone from the watch side too',
                  'The watch alarms when it loses the phone.', true),
              sw(
                  'findPhone',
                  'Let the watch ring the phone',
                  'Press UP on the watch to ring the phone for up to 60 s.',
                  true),
              _section(context, 'Theft response'),
              ListTile(
                key: const Key('phoneLockRow'),
                leading: const Icon(Icons.lock_outline),
                title: Text(
                    tr(context, 'Lock the phone when a theft alarm starts')),
                subtitle: Text(lock == 'available'
                    ? tr(context,
                        'Permission granted. Locking does not prevent power-off or reset.')
                    : tr(context,
                        'Needs the "device admin" permission (lock only). Locking does not prevent power-off or reset.')),
                trailing: lock == 'available'
                    ? Switch(
                        key: const Key('feature_phoneLockOnTheft'),
                        value: _flag(f, 'phoneLockOnTheft', false),
                        onChanged: (v) => _set('phoneLockOnTheft', v),
                      )
                    : TextButton(
                        key: const Key('grantPhoneLock'),
                        onPressed: () => controller.control(
                            'Phone lock permission', 'requestPhoneLockGrant'),
                        child: Text(tr(context, 'Grant')),
                      ),
              ),
              _section(context, 'Location'),
              sw(
                  'recordLocation',
                  'Remember where each incident happened',
                  'Stores the last known phone location on this device only. Needs location permission.',
                  false),
            ],
          ),
        );
      },
    );
  }

  Widget _section(BuildContext context, String title) => Padding(
        padding: const EdgeInsets.fromLTRB(8, 18, 8, 4),
        child: Text(tr(context, title),
            style: Theme.of(context).textTheme.titleMedium),
      );
}

/// 0.1.0.33 / 0.1.0.34 find devices.
class FindDevicesScreen extends StatelessWidget {
  const FindDevicesScreen({super.key, required this.controller});

  final ProtectionController controller;

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: controller,
      builder: (context, _) {
        final locating = controller.snapshot.raw['locatingPhone'] == true;
        return Scaffold(
          appBar: AppBar(title: Text(tr(context, 'Find my devices'))),
          body: ListView(
            padding: const EdgeInsets.all(16),
            children: [
              Card(
                child: ListTile(
                  leading: const Icon(Icons.watch),
                  title: Text(tr(context, 'Find my watch')),
                  subtitle: Text(tr(context,
                      'The watch vibrates and beeps for a few seconds. Delivery is not confirmed; it needs the watch in Bluetooth range.')),
                  trailing: FilledButton(
                    key: const Key('findWatch'),
                    onPressed: () =>
                        controller.control('Find watch', 'findWatch'),
                    child: Text(tr(context, 'Ring')),
                  ),
                ),
              ),
              Card(
                child: ListTile(
                  leading: const Icon(Icons.phone_android),
                  title: Text(tr(context, 'Find my phone')),
                  subtitle: Text(locating
                      ? tr(context, 'The phone is ringing (stops after 60 s).')
                      : tr(context,
                          'Press UP on the watch to ring this phone.')),
                  trailing: locating
                      ? FilledButton(
                          key: const Key('stopFindPhone'),
                          onPressed: () => controller.control(
                              'Stop ringing', 'findPhoneStop'),
                          child: Text(tr(context, 'Stop')),
                        )
                      : null,
                ),
              ),
            ],
          ),
        );
      },
    );
  }
}

/// 0.1.0.35 last known location and 0.1.0.36 local incident map: no map tiles, no network.
class IncidentsScreen extends StatefulWidget {
  const IncidentsScreen({super.key, required this.controller});

  final ProtectionController controller;

  @override
  State<IncidentsScreen> createState() => _IncidentsScreenState();
}

class _IncidentsScreenState extends State<IncidentsScreen> {
  List<Map<Object?, Object?>> items = const <Map<Object?, Object?>>[];
  bool loaded = false;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    final value = await widget.controller.query('Incidents', 'queryIncidents');
    if (!mounted) return;
    setState(() {
      loaded = true;
      items = value is List
          ? value.whereType<Map>().cast<Map<Object?, Object?>>().toList()
          : const <Map<Object?, Object?>>[];
    });
  }

  @override
  Widget build(BuildContext context) {
    final located = items
        .where((e) => e['latitude'] is num && e['longitude'] is num)
        .toList();
    return Scaffold(
      appBar:
          AppBar(title: Text(tr(context, 'Incidents and last known location'))),
      body: !loaded
          ? const Center(child: CircularProgressIndicator())
          : ListView(
              padding: const EdgeInsets.all(12),
              children: [
                if (items.isEmpty)
                  Card(
                    child: ListTile(
                      key: const Key('noIncidents'),
                      title: Text(tr(context, 'No incidents recorded.')),
                    ),
                  ),
                if (located.isNotEmpty) ...[
                  SizedBox(
                    height: 220,
                    child: Card(
                      child: CustomPaint(
                        key: const Key('incidentMap'),
                        painter: IncidentMapPainter(
                          points: [
                            for (final e in located)
                              (
                                (e['latitude'] as num).toDouble(),
                                (e['longitude'] as num).toDouble()
                              )
                          ],
                          color: Theme.of(context).colorScheme.primary,
                          textColor: Theme.of(context).colorScheme.onSurface,
                        ),
                        child: const SizedBox.expand(),
                      ),
                    ),
                  ),
                  Padding(
                    padding: const EdgeInsets.symmetric(horizontal: 8),
                    child: Text(
                        tr(context,
                            'Relative positions only (north is up). Stored on this phone; no map service is contacted. Newest incident is highlighted.'),
                        style: Theme.of(context).textTheme.bodySmall),
                  ),
                ],
                for (final e in items)
                  Card(
                    child: ListTile(
                      key: Key('incident_${e['id']}'),
                      leading: Icon(e['outcome'] == null
                          ? Icons.warning_amber
                          : Icons.history),
                      title: Text('${e['trigger']} · ${e['stage']}'),
                      subtitle: Text(
                          '${tr(context, 'Result')}: ${e['outcome'] ?? tr(context, 'in progress')}'
                          '${e['latitude'] is num ? '\n${(e['latitude'] as num).toStringAsFixed(5)}, ${(e['longitude'] as num).toStringAsFixed(5)} (±${e['accuracyM']} m)' : ''}'),
                    ),
                  ),
              ],
            ),
    );
  }
}

/// Plots incident coordinates relative to each other with a simple equirectangular projection.
class IncidentMapPainter extends CustomPainter {
  IncidentMapPainter({
    required this.points,
    required this.color,
    required this.textColor,
  });

  /// (latitude, longitude), newest first.
  final List<(double, double)> points;
  final Color color;
  final Color textColor;

  @override
  void paint(Canvas canvas, Size size) {
    if (points.isEmpty) return;
    final meanLat =
        points.map((p) => p.$1).reduce((a, b) => a + b) / points.length;
    final kx = math.cos(meanLat * math.pi / 180);
    final xs = [for (final p in points) p.$2 * kx];
    final ys = [for (final p in points) p.$1];
    var minX = xs.reduce(math.min), maxX = xs.reduce(math.max);
    var minY = ys.reduce(math.min), maxY = ys.reduce(math.max);
    final spanX = math.max(maxX - minX, 1e-5);
    final spanY = math.max(maxY - minY, 1e-5);
    const pad = 28.0;
    final scale = math.min(
        (size.width - 2 * pad) / spanX, (size.height - 2 * pad) / spanY);
    final offX = (size.width - spanX * scale) / 2;
    final offY = (size.height - spanY * scale) / 2;
    final grid = Paint()
      ..color = textColor.withValues(alpha: 0.12)
      ..strokeWidth = 1;
    for (var i = 1; i < 4; i++) {
      canvas.drawLine(Offset(size.width * i / 4, 0),
          Offset(size.width * i / 4, size.height), grid);
      canvas.drawLine(Offset(0, size.height * i / 4),
          Offset(size.width, size.height * i / 4), grid);
    }
    for (var i = points.length - 1; i >= 0; i--) {
      final x = offX + (xs[i] - minX) * scale;
      final y = size.height - (offY + (ys[i] - minY) * scale);
      final newest = i == 0;
      canvas.drawCircle(Offset(x, y), newest ? 9 : 5,
          Paint()..color = newest ? color : color.withValues(alpha: 0.45));
    }
    final north = TextPainter(
      text: TextSpan(
          text: 'N ↑', style: TextStyle(color: textColor, fontSize: 12)),
      textDirection: TextDirection.ltr,
    )..layout();
    north.paint(canvas, const Offset(8, 6));
  }

  @override
  bool shouldRepaint(IncidentMapPainter old) =>
      old.points != points || old.color != color;
}

/// 0.1.0.21 protected security event journal.
class JournalScreen extends StatefulWidget {
  const JournalScreen({super.key, required this.controller});

  final ProtectionController controller;

  @override
  State<JournalScreen> createState() => _JournalScreenState();
}

class _JournalScreenState extends State<JournalScreen> {
  Map<Object?, Object?> data = const <Object?, Object?>{};
  bool loaded = false;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    final value = await widget.controller.query('Journal', 'queryJournal');
    if (!mounted) return;
    setState(() {
      loaded = true;
      data = value is Map ? value : const <Object?, Object?>{};
    });
  }

  @override
  Widget build(BuildContext context) {
    final entries = data['entries'] is List
        ? (data['entries'] as List).whereType<Map>().toList()
        : const <Map>[];
    final intact = data['intact'] != false;
    return Scaffold(
      appBar: AppBar(title: Text(tr(context, 'Security journal'))),
      body: !loaded
          ? const Center(child: CircularProgressIndicator())
          : ListView(
              padding: const EdgeInsets.all(12),
              children: [
                Card(
                  color: intact
                      ? null
                      : Theme.of(context).colorScheme.errorContainer,
                  child: ListTile(
                    key: const Key('journalIntegrity'),
                    leading: Icon(intact
                        ? Icons.verified_outlined
                        : Icons.report_problem),
                    title: Text(intact
                        ? tr(context, 'Journal integrity check passed')
                        : tr(context, 'Journal integrity check FAILED')),
                    subtitle: Text(tr(context,
                        'Detects edits to entries. It cannot stop someone who controls this phone completely.')),
                  ),
                ),
                for (final e in entries)
                  ListTile(
                    dense: true,
                    key: Key('journal_${e['seq']}'),
                    title: Text('${e['type']}: ${e['detail']}'),
                    subtitle: Text(DateTime.fromMillisecondsSinceEpoch(
                            ((e['epochSeconds'] as num?) ?? 0).toInt() * 1000,
                            isUtc: true)
                        .toIso8601String()),
                  ),
              ],
            ),
    );
  }
}

/// 0.1.0.46 self-diagnostics and repair guidance.
class SelfCheckScreen extends StatefulWidget {
  const SelfCheckScreen({super.key, required this.controller});

  final ProtectionController controller;

  /// Repair ids that map to an existing native prerequisite action (null: no in-app fix).
  static String? prerequisiteFor(String? repair) =>
      _SelfCheckScreenState.prerequisiteFor(repair);

  @override
  State<SelfCheckScreen> createState() => _SelfCheckScreenState();
}

class _SelfCheckScreenState extends State<SelfCheckScreen> {
  List<Map<Object?, Object?>> findings = const <Map<Object?, Object?>>[];
  bool loaded = false;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    final value =
        await widget.controller.query('Self check', 'queryDiagnostics');
    if (!mounted) return;
    setState(() {
      loaded = true;
      findings = value is List
          ? value.whereType<Map>().cast<Map<Object?, Object?>>().toList()
          : const <Map<Object?, Object?>>[];
    });
  }

  /// Repair ids that map to an existing native prerequisite action.
  static String? prerequisiteFor(String? repair) => switch (repair) {
        'open_bluetooth_settings' => 'bluetoothEnabled',
        'open_app_permissions' => 'bluetoothPermission',
        'open_notification_settings' => 'notificationPermission',
        'open_battery_settings' => 'batteryOptimization',
        'open_fullscreen_settings' => 'fullScreenIntent',
        _ => null,
      };

  @override
  Widget build(BuildContext context) {
    final serious = findings
        .where((f) => f['severity'] == 'high' || f['severity'] == 'medium')
        .length;
    return Scaffold(
      appBar: AppBar(
        title: Text(tr(context, 'Self check')),
        actions: [
          IconButton(onPressed: _load, icon: const Icon(Icons.refresh))
        ],
      ),
      body: !loaded
          ? const Center(child: CircularProgressIndicator())
          : ListView(
              padding: const EdgeInsets.all(12),
              children: [
                Card(
                  child: ListTile(
                    key: const Key('selfCheckSummary'),
                    leading: Icon(serious == 0
                        ? Icons.check_circle_outline
                        : Icons.warning_amber),
                    title: Text(serious == 0
                        ? tr(context,
                            'No problems that reduce protection were found.')
                        : tr(context, '{n} problem(s) reduce protection',
                            {'n': serious})),
                    subtitle: Text(tr(context,
                        'This check cannot prove that protection works. Test with the watch in real use.')),
                  ),
                ),
                for (final f in findings)
                  Card(
                    child: ListTile(
                      key: Key('finding_${f['id']}'),
                      leading: Icon(switch ('${f['severity']}') {
                        'high' => Icons.error,
                        'medium' => Icons.warning_amber,
                        _ => Icons.info_outline,
                      }),
                      title: Text('${f['title']}'),
                      subtitle: Text('${f['guidance']}'),
                      trailing: prerequisiteFor(f['repair']?.toString()) == null
                          ? null
                          : TextButton(
                              key: Key('repair_${f['id']}'),
                              onPressed: () async {
                                await widget.controller.prerequisiteAction(
                                    prerequisiteFor(f['repair']?.toString())!);
                                await _load();
                              },
                              child: Text(tr(context, 'Fix')),
                            ),
                    ),
                  ),
              ],
            ),
    );
  }
}

/// 0.1.0.44 local reliability analytics and 0.1.0.45 power counters.
class ReliabilityScreen extends StatefulWidget {
  const ReliabilityScreen({super.key, required this.controller});

  final ProtectionController controller;

  @override
  State<ReliabilityScreen> createState() => _ReliabilityScreenState();
}

class _ReliabilityScreenState extends State<ReliabilityScreen> {
  Map<Object?, Object?> data = const <Object?, Object?>{};
  bool loaded = false;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    final value =
        await widget.controller.query('Reliability', 'queryReliability');
    if (!mounted) return;
    setState(() {
      loaded = true;
      data = value is Map ? value : const <Object?, Object?>{};
    });
  }

  String _pct(Object? v) =>
      v is num ? '${(v * 100).toStringAsFixed(1)} %' : '—';

  @override
  Widget build(BuildContext context) {
    final power = data['power'] is Map ? data['power'] as Map : const {};
    Widget row(String label, String value) => ListTile(
          dense: true,
          title: Text(tr(context, label)),
          trailing: Text(value),
        );
    return Scaffold(
      appBar: AppBar(title: Text(tr(context, 'Reliability and power'))),
      body: !loaded
          ? const Center(child: CircularProgressIndicator())
          : ListView(
              padding: const EdgeInsets.all(12),
              children: [
                Padding(
                  padding: const EdgeInsets.all(8),
                  child: Text(tr(context,
                      'Counters stay on this phone. They describe this phone and watch only.')),
                ),
                row('Protected share of armed time',
                    _pct(data['protectedRatio'])),
                row('Time armed',
                    _fmtDuration(context, (data['armedMs'] as num?) ?? 0)),
                row('Separations (grace started)',
                    '${data['graceEntries'] ?? 0}'),
                row('Recovered before the alarm', _pct(data['recoveredRatio'])),
                row(
                    'Average recovery time',
                    data['meanRecoveryMs'] is num
                        ? _fmtDuration(context, data['meanRecoveryMs'] as num)
                        : '—'),
                row('Alarms', '${data['alarms'] ?? 0}'),
                row('Degraded periods', '${data['degradations'] ?? 0}'),
                const Divider(),
                row('Wake lock held',
                    _fmtDuration(context, (power['wakeLockMs'] as num?) ?? 0)),
                row('Health checks', '${power['healthTicks'] ?? 0}'),
                row('Messages to the watch', '${power['watchMessages'] ?? 0}'),
                Padding(
                  padding: const EdgeInsets.all(8),
                  child: Text(
                      tr(context,
                          'Battery drain is not measured by the app. Protection is never slowed down to save power.'),
                      style: Theme.of(context).textTheme.bodySmall),
                ),
              ],
            ),
    );
  }
}

/// 0.1.0.47 encrypted configuration backup. Export and restore each require fingerprint/PIN.
class BackupScreen extends StatefulWidget {
  const BackupScreen({super.key, required this.controller});

  final ProtectionController controller;

  @override
  State<BackupScreen> createState() => _BackupScreenState();
}

class _BackupScreenState extends State<BackupScreen> {
  final passphrase = TextEditingController();
  final backupText = TextEditingController();
  String? message;

  @override
  void dispose() {
    passphrase.dispose();
    backupText.dispose();
    super.dispose();
  }

  Future<void> _export() async {
    if (passphrase.text.length < 10) {
      setState(() => message =
          tr(context, 'The passphrase needs at least 10 characters.'));
      return;
    }
    final value = await widget.controller.query(
        'Export backup', 'exportBackup', {'passphrase': passphrase.text});
    if (!mounted) return;
    setState(() {
      if (value is String) {
        backupText.text = value;
        message = tr(context,
            'Backup created. Copy it somewhere safe. Without the passphrase it cannot be opened.');
      } else {
        message = widget.controller.actionError ??
            tr(context, 'Export was cancelled.');
      }
    });
  }

  Future<void> _restore() async {
    final applied = await widget.controller.control(
        'Restore backup',
        'restoreBackup',
        {'backup': backupText.text.trim(), 'passphrase': passphrase.text});
    if (!mounted) return;
    setState(() => message = applied && widget.controller.actionError == null
        ? tr(context, 'Configuration restored.')
        : widget.controller.actionError ??
            tr(context, 'Restore was cancelled.'));
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: Text(tr(context, 'Encrypted backup'))),
      body: ListView(
        padding: const EdgeInsets.all(16),
        children: [
          Text(tr(context,
              'The backup holds settings, profiles and automatic rules. It never contains the journal, locations or incident history. Both actions ask for your fingerprint or PIN; restoring is only possible while protection is off.')),
          const SizedBox(height: 12),
          TextField(
            key: const Key('backupPassphrase'),
            controller: passphrase,
            obscureText: true,
            decoration: InputDecoration(
                labelText: tr(context, 'Passphrase (10+ characters)'),
                border: const OutlineInputBorder()),
          ),
          const SizedBox(height: 12),
          TextField(
            key: const Key('backupText'),
            controller: backupText,
            maxLines: 6,
            decoration: InputDecoration(
                labelText: tr(context, 'Backup text'),
                border: const OutlineInputBorder()),
          ),
          const SizedBox(height: 12),
          Wrap(spacing: 8, children: [
            FilledButton(
              key: const Key('exportBackup'),
              onPressed: _export,
              child: Text(tr(context, 'Create backup')),
            ),
            OutlinedButton(
              key: const Key('copyBackup'),
              onPressed: () =>
                  Clipboard.setData(ClipboardData(text: backupText.text)),
              child: Text(tr(context, 'Copy')),
            ),
            OutlinedButton(
              key: const Key('restoreBackup'),
              onPressed: _restore,
              child: Text(tr(context, 'Restore')),
            ),
          ]),
          if (message != null)
            Padding(
              padding: const EdgeInsets.only(top: 12),
              child: Text(message!, key: const Key('backupMessage')),
            ),
          const Divider(height: 32),
          OutlinedButton.icon(
            key: const Key('deleteData'),
            icon: const Icon(Icons.delete_outline),
            label: Text(tr(context, 'Delete incidents, journal and counters')),
            onPressed: () =>
                widget.controller.control('Delete data', 'deleteData'),
          ),
        ],
      ),
    );
  }
}
