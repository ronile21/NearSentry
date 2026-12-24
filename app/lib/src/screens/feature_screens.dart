import 'dart:math' as math;

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../controllers/protection_controller.dart';
import '../l10n/codes.dart';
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

  Future<void> _set(String key, bool value) async {
    final applied = await controller
        .control('Feature switch', 'updateFeatures', {key: value});
    // Android is asked for the location permission only here, when the owner switches the feature on.
    if (applied &&
        key == 'recordLocation' &&
        value &&
        controller.snapshot.raw['locationPermission'] == 'no_permission') {
      await controller.prerequisiteAction('locationPermission');
    }
  }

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
                    title: Text(nativeText(context, controller.actionError!)),
                  ),
                ),
              _section(context, 'Alarm stages'),
              sw(
                  'elevatedStage',
                  'Early alert before the alarm',
                  'At half of the grace the phone and watch alert you. The alarm time does not change.',
                  true),
              _section(context, 'Effects'),
              sw('watchAlert', 'Vibrate on the watch',
                  'Off: the watch still shows the alarm on its screen.', true),
              sw('watchSound', 'Sound on the watch',
                  'Off: the watch still shows the alarm on its screen.', true),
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
                    subtitle: Text([
                      codeText(context, plan['stage']),
                      for (final (key, label) in const [
                        ('phoneSound', 'Alarm sound'),
                        ('phoneVibration', 'Alarm vibration'),
                        ('phoneFlash', 'Flash the camera light'),
                        ('watchAlert', 'Vibrate on the watch'),
                      ])
                        if (plan[key] == true) tr(context, label),
                    ].join(' · ')),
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
              if (_flag(f, 'recordLocation', false) &&
                  snap.raw['locationPermission'] == 'no_permission')
                ListTile(
                  key: const Key('locationMissing'),
                  leading: const Icon(Icons.location_off_outlined),
                  title: Text(tr(context,
                      'Location permission is missing, so no place is recorded.')),
                  trailing: TextButton(
                    key: const Key('grantLocation'),
                    onPressed: () =>
                        controller.prerequisiteAction('locationPermission'),
                    child: Text(tr(context, 'Grant')),
                  ),
                ),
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
        final find = controller.snapshot.section('findWatch');
        final phase = '${find['phase'] ?? 'idle'}';
        final active = phase == 'requesting' || phase == 'acknowledged';
        return Scaffold(
          appBar: AppBar(title: Text(tr(context, 'Find my devices'))),
          body: ListView(
            padding: const EdgeInsets.all(16),
            children: [
              Card(
                child: ListTile(
                  leading: const Icon(Icons.watch),
                  title: Text(tr(context, 'Find my watch')),
                  subtitle: Text(
                    switch (phase) {
                      'requesting' => tr(context, 'Asking the watch...'),
                      'acknowledged' => tr(context,
                          'The watch received the request. This does not prove that you can hear it.'),
                      'unconfirmed' => tr(context,
                          'No answer. The watch may be out of range or its app closed.'),
                      'unavailable' =>
                        tr(context, 'The watch cannot be reached right now.'),
                      _ => tr(context,
                          'The watch vibrates and beeps for a few seconds. It must be in Bluetooth range.'),
                    },
                    key: const Key('findWatchStatus'),
                  ),
                  trailing: active
                      ? OutlinedButton(
                          key: const Key('stopFindWatch'),
                          onPressed: () => controller.control(
                              'Stop ringing', 'findWatchStop'),
                          child: Text(tr(context, 'Stop')),
                        )
                      : FilledButton(
                          key: const Key('findWatch'),
                          onPressed: () =>
                              controller.control('Find watch', 'findWatch'),
                          child: Text(tr(context, 'Ring')),
                        ),
                ),
              ),
              if (controller.actionError != null)
                Padding(
                  padding: const EdgeInsets.all(8),
                  child: Text(nativeText(context, controller.actionError!),
                      key: const Key('findError')),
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

  /// Days to show; 0 = everything that is stored.
  int days = 0;
  bool alarmsOnly = false;
  String? selected;

  @override
  void initState() {
    super.initState();
    _load();
  }

  void _select(String? id) => setState(() => selected = id);

  Future<void> _change(String method, Map<String, Object?> args) async {
    await widget.controller.control('Incidents', method, args);
    await _load();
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
    final since = days == 0
        ? 0
        : DateTime.now().millisecondsSinceEpoch ~/ 1000 - days * 86400;
    final shown = items
        .where((e) =>
            ((e['startedEpochSeconds'] as num?) ?? 0) >= since &&
            (!alarmsOnly || e['stage'] == 'full'))
        .toList();
    final located = shown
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
                Wrap(
                  spacing: 8,
                  children: [
                    for (final (n, label) in const [
                      (0, 'Everything'),
                      (7, 'Last 7 days'),
                      (30, 'Last 30 days'),
                    ])
                      ChoiceChip(
                        label: Text(tr(context, label)),
                        selected: days == n,
                        onSelected: (_) => setState(() => days = n),
                      ),
                    FilterChip(
                      key: const Key('alarmsOnly'),
                      label: Text(tr(context, 'Alarms only')),
                      selected: alarmsOnly,
                      onSelected: (v) => setState(() => alarmsOnly = v),
                    ),
                  ],
                ),
                if (shown.isEmpty)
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
                          highlighted: math.max(0,
                              located.indexWhere((e) => e['id'] == selected)),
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
                            'Last known positions relative to each other (north is up), not a live position. No map service is contacted. The newest or selected incident is highlighted.'),
                        style: Theme.of(context).textTheme.bodySmall),
                  ),
                ],
                for (final e in shown) _incident(context, e),
              ],
            ),
    );
  }
}

extension on _IncidentsScreenState {
  Widget _incident(BuildContext context, Map<Object?, Object?> e) {
    final open = e['outcome'] == null;
    final id = '${e['id']}';
    final place = e['latitude'] is num && e['longitude'] is num;
    return Card(
      child: ExpansionTile(
        key: Key('incident_$id'),
        leading: Icon(e['stage'] == 'full'
            ? Icons.notification_important_outlined
            : open
                ? Icons.warning_amber
                : Icons.history),
        title: Text(e['startedEpochSeconds'] is num
            ? localTime(e['startedEpochSeconds'] as num)
            : codeText(context, e['trigger'])),
        subtitle: Text([
          codeText(context, e['stage']),
          open ? tr(context, 'in progress') : codeText(context, e['outcome']),
        ].join(' · ')),
        onExpansionChanged: (value) => _select(value ? id : null),
        expandedCrossAxisAlignment: CrossAxisAlignment.start,
        childrenPadding: const EdgeInsets.fromLTRB(16, 0, 16, 12),
        children: [
          Text(codeText(context, e['trigger'])),
          if (e['durationMs'] is num)
            Text(tr(context, 'Lasted {t}',
                {'t': _fmtDuration(context, e['durationMs'] as num)})),
          if (place) ...[
            Text(
              '${(e['latitude'] as num).toStringAsFixed(5)}, ${(e['longitude'] as num).toStringAsFixed(5)} (±${(e['accuracyM'] as num?)?.round() ?? '?'} m)',
              textDirection: TextDirection.ltr,
            ),
            Text(tr(context, 'Position was {age} old (source: {source})', {
              'age': _fmtDuration(
                  context, ((e['fixAgeSeconds'] as num?) ?? 0) * 1000),
              'source': e['fixProvider'] ?? '?',
            })),
          ] else
            Text(tr(context, 'No position was recorded.')),
          if (!open)
            Wrap(
              spacing: 8,
              children: [
                for (final label in const ['false_alarm', 'real'])
                  ChoiceChip(
                    key: Key('label_${label}_$id'),
                    label: Text(codeText(context, label)),
                    selected: e['label'] == label,
                    onSelected: (v) => _change(
                        'labelIncident', {'id': id, 'label': v ? label : ''}),
                  ),
                TextButton.icon(
                  key: Key('delete_$id'),
                  icon: const Icon(Icons.delete_outline),
                  label: Text(tr(context, 'Delete')),
                  onPressed: () => _change('deleteIncident', {'id': id}),
                ),
              ],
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
    this.highlighted = 0,
  });

  final int highlighted;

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
      final newest = i == highlighted;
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
      old.points != points ||
      old.color != color ||
      old.highlighted != highlighted;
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
  final search = TextEditingController();
  String? type;
  int days = 0;
  bool loaded = false;
  String? message;

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void dispose() {
    search.dispose();
    super.dispose();
  }

  Future<void> _load() async {
    final value = await widget.controller.query('Journal', 'queryJournal', {
      'type': type,
      'text': search.text.trim(),
      'days': days,
    });
    if (!mounted) return;
    setState(() {
      loaded = true;
      data = value is Map ? value : const <Object?, Object?>{};
    });
  }

  Future<void> _export() async {
    final value =
        await widget.controller.query('Export journal', 'exportJournal');
    if (value is String) await Clipboard.setData(ClipboardData(text: value));
    if (!mounted) return;
    setState(() => message = value is String
        ? tr(context,
            'Copied. Names, identifiers and places are removed from this copy.')
        : tr(context, 'Export was cancelled.'));
  }

  @override
  Widget build(BuildContext context) {
    final entries = data['entries'] is List
        ? (data['entries'] as List).whereType<Map>().toList()
        : const <Map>[];
    final types = data['types'] is List
        ? [for (final t in data['types'] as List) '$t']
        : const <String>[];
    final intact = data['intact'] != false;
    return Scaffold(
      appBar: AppBar(
        title: Text(tr(context, 'Security journal')),
        actions: [
          IconButton(
            key: const Key('exportJournal'),
            tooltip: tr(context, 'Copy for sharing'),
            icon: const Icon(Icons.copy_all_outlined),
            onPressed: _export,
          ),
        ],
      ),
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
                if (message != null)
                  Padding(
                    padding: const EdgeInsets.all(8),
                    child: Text(message!, key: const Key('journalMessage')),
                  ),
                TextField(
                  key: const Key('journalSearch'),
                  controller: search,
                  textInputAction: TextInputAction.search,
                  onSubmitted: (_) => _load(),
                  decoration: InputDecoration(
                    prefixIcon: const Icon(Icons.search),
                    labelText: tr(context, 'Search'),
                  ),
                ),
                const SizedBox(height: 8),
                DropdownButton<String?>(
                  key: const Key('journalType'),
                  isExpanded: true,
                  value: types.contains(type) ? type : null,
                  items: [
                    DropdownMenuItem(
                        value: null, child: Text(tr(context, 'All types'))),
                    for (final t in types)
                      DropdownMenuItem(
                          value: t, child: Text(codeText(context, t))),
                  ],
                  onChanged: (v) {
                    type = v;
                    _load();
                  },
                ),
                Wrap(
                  spacing: 8,
                  children: [
                    for (final (n, label) in const [
                      (0, 'Everything'),
                      (1, 'Last 24 hours'),
                      (7, 'Last 7 days'),
                    ])
                      ChoiceChip(
                        label: Text(tr(context, label)),
                        selected: days == n,
                        onSelected: (_) {
                          days = n;
                          _load();
                        },
                      ),
                  ],
                ),
                if (entries.isEmpty)
                  Padding(
                    padding: const EdgeInsets.all(16),
                    child: Text(tr(context, 'Nothing matches.')),
                  ),
                for (final e in entries)
                  ListTile(
                    dense: true,
                    key: Key('journal_${e['seq']}'),
                    title: Text(codeText(context, e['type'])),
                    subtitle: Text(codeText(context, e['detail'])),
                    trailing: Text(localTime((e['epochSeconds'] as num?) ?? 0)),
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
  List<Map<Object?, Object?>> checks = const <Map<Object?, Object?>>[];
  num checkedAt = 0;
  bool loaded = false;

  @override
  void initState() {
    super.initState();
    _load();
  }

  static List<Map<Object?, Object?>> _maps(Object? value) => value is List
      ? value.whereType<Map>().cast<Map<Object?, Object?>>().toList()
      : const <Map<Object?, Object?>>[];

  Future<void> _load() async {
    setState(() => loaded = false);
    // Asks the watch and the monitor for fresh evidence, with a fixed time limit.
    await widget.controller.control('Self check', 'startDiagnostics');
    await Future<void>.delayed(const Duration(seconds: 2));
    final value =
        await widget.controller.query('Self check', 'queryDiagnostics');
    if (!mounted) return;
    final map = value is Map ? value : const <Object?, Object?>{};
    setState(() {
      loaded = true;
      findings = _maps(map['findings']);
      checks = _maps(map['checks']);
      checkedAt = (map['checkedEpochSeconds'] as num?) ?? 0;
    });
  }

  /// Repair ids that map to an existing native prerequisite action.
  static String? prerequisiteFor(String? repair) => switch (repair) {
        'open_bluetooth_settings' => 'bluetoothEnabled',
        'open_app_permissions' => 'bluetoothPermission',
        'open_notification_settings' => 'notificationPermission',
        'open_battery_settings' => 'batteryOptimization',
        'open_fullscreen_settings' => 'fullScreenIntent',
        'request_location_permission' => 'locationPermission',
        _ => null,
      };

  /// Statuses and reason codes only: no device name, identifier or place.
  Future<void> _copy() => Clipboard.setData(ClipboardData(
          text: [
        'NearSentry self check ${localTime(checkedAt)}',
        for (final c in checks) '${c['id']}: ${c['status']} (${c['reason']})',
      ].join('\n')));

  @override
  Widget build(BuildContext context) {
    final serious = findings
        .where((f) => f['severity'] == 'high' || f['severity'] == 'medium')
        .length;
    // No answer from the native layer is a problem, not a clean result.
    final failed = loaded && checks.isEmpty;
    return Scaffold(
      appBar: AppBar(
        title: Text(tr(context, 'Self check')),
        actions: [
          IconButton(
              key: const Key('copyChecks'),
              tooltip: tr(context, 'Copy for sharing'),
              onPressed: loaded ? _copy : null,
              icon: const Icon(Icons.copy_all_outlined)),
          IconButton(
              tooltip: tr(context, 'Check again'),
              onPressed: loaded ? _load : null,
              icon: const Icon(Icons.refresh)),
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
                    leading: Icon(serious == 0 && !failed
                        ? Icons.check_circle_outline
                        : Icons.warning_amber),
                    title: Text(failed
                        ? tr(context, 'The check could not run.')
                        : serious == 0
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
                      title: Text(nativeText(context, '${f['title']}')),
                      subtitle: Text(nativeText(context, '${f['guidance']}')),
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
                if (checks.isNotEmpty)
                  Padding(
                    padding: const EdgeInsets.fromLTRB(8, 18, 8, 4),
                    child: Text(
                        tr(context, 'All checks, {time}',
                            {'time': localTime(checkedAt)}),
                        style: Theme.of(context).textTheme.titleMedium),
                  ),
                for (final c in checks)
                  ListTile(
                    dense: true,
                    key: Key('check_${c['id']}'),
                    leading: Icon(switch ('${c['status']}') {
                      'healthy' => Icons.check_circle_outline,
                      'degraded' => Icons.warning_amber,
                      'unavailable' => Icons.error_outline,
                      _ => Icons.help_outline,
                    }),
                    title: Text(codeText(context, c['id'])),
                    subtitle: Text([
                      codeText(context, c['status']),
                      if (((c['failedRuns'] as num?) ?? 0) > 1)
                        tr(context, 'failed {n} times in recent checks',
                            {'n': c['failedRuns']}),
                    ].join(' · ')),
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
  int days = 30;
  Map<Object?, Object?> data = const <Object?, Object?>{};
  bool loaded = false;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    final value = await widget.controller
        .query('Reliability', 'queryReliability', {'days': days});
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
    final window = data['window'] is Map ? data['window'] as Map : const {};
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
                Wrap(
                  spacing: 8,
                  children: [
                    for (final (n, label) in const [
                      (7, 'Last 7 days'),
                      (30, 'Last 30 days'),
                      (0, 'Everything'),
                    ])
                      ChoiceChip(
                        key: Key('window_$n'),
                        label: Text(tr(context, label)),
                        selected: days == n,
                        onSelected: (_) {
                          days = n;
                          _load();
                        },
                      ),
                  ],
                ),
                row('Finished incidents', '${window['incidents'] ?? 0}'),
                row('The watch came back in time',
                    '${window['recovered'] ?? 0} / ${window['incidents'] ?? 0}'),
                row('Full alarm',
                    '${window['reachedAlarm'] ?? 0} / ${window['incidents'] ?? 0}'),
                row('Marked by you as false alarm',
                    '${window['labelledFalse'] ?? 0}'),
                row('Marked by you as real', '${window['labelledReal'] ?? 0}'),
                row('Not marked', '${window['unlabelled'] ?? 0}'),
                row(
                    'Typical time until the watch came back',
                    window['recoveryMedianMs'] is num
                        ? _fmtDuration(
                            context, window['recoveryMedianMs'] as num)
                        : '—'),
                Padding(
                  padding: const EdgeInsets.symmetric(horizontal: 16),
                  child: Text(
                    [
                      tr(
                          context,
                          'Based on {n} measured incidents, {m} without a time. Definition version {v}.',
                          {
                            'n': window['recoverySamples'] ?? 0,
                            'm': window['recoveryMissing'] ?? 0,
                            'v': window['definitionVersion'] ?? 0,
                          }),
                      if (window['historyFull'] == true)
                        tr(context,
                            'The history is full, so older incidents are missing here.'),
                    ].join(' '),
                    key: const Key('windowNote'),
                    style: Theme.of(context).textTheme.bodySmall,
                  ),
                ),
                const Divider(),
                Padding(
                  padding: const EdgeInsets.symmetric(horizontal: 16),
                  child: Text(
                      tr(context, 'Since the counters were last deleted'),
                      style: Theme.of(context).textTheme.titleSmall),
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
        message = _error('Export was cancelled.');
      }
    });
  }

  String _error(String fallback) {
    final error = widget.controller.actionError;
    return error == null ? tr(context, fallback) : nativeText(context, error);
  }

  Future<void> _restore() async {
    final args = {
      'backup': backupText.text.trim(),
      'passphrase': passphrase.text
    };
    final rows = await widget.controller
        .query('Restore preview', 'previewRestore', args);
    if (!mounted) return;
    if (rows is! List) {
      setState(() => message = _error('Restore was cancelled.'));
      return;
    }
    final agreed = await showDialog<bool>(
      context: context,
      builder: (dialog) => AlertDialog(
        title: Text(tr(dialog, 'What will change')),
        content: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              if (rows.isEmpty)
                Text(tr(dialog, 'Nothing: the backup matches this phone.')),
              for (final row in rows.whereType<Map>())
                Text(
                    '${codeText(dialog, row['field'])}: ${codeText(dialog, row['from'])} → ${codeText(dialog, row['to'])}'),
            ],
          ),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(dialog).pop(false),
            child: Text(tr(dialog, 'Cancel')),
          ),
          FilledButton(
            key: const Key('confirmRestore'),
            onPressed: () => Navigator.of(dialog).pop(true),
            child: Text(tr(dialog, 'Restore')),
          ),
        ],
      ),
    );
    if (agreed != true || !mounted) return;
    final applied = await widget.controller
        .control('Restore backup', 'restoreBackup', args);
    if (!mounted) return;
    setState(() => message = applied && widget.controller.actionError == null
        ? tr(context, 'Configuration restored.')
        : _error('Restore was cancelled.'));
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: Text(tr(context, 'Encrypted backup'))),
      body: ListView(
        padding: const EdgeInsets.all(16),
        children: [
          Text(tr(context,
              'The backup holds settings, profiles and automatic rules. It never contains the trusted watch, the pairing key, the journal, locations or incident history. Both actions ask for your fingerprint or PIN; restoring is only possible while protection is off.')),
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
