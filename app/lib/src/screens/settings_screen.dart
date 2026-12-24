import 'package:flutter/material.dart';

import '../controllers/protection_controller.dart';
import '../models/sentry_models.dart';
import '../app_info.dart';
import '../l10n/tr.dart';
import 'about_screen.dart';

class SettingsScreen extends StatefulWidget {
  const SettingsScreen({super.key, required this.controller});

  final ProtectionController controller;

  @override
  State<SettingsScreen> createState() => _SettingsScreenState();
}

class _SettingsScreenState extends State<SettingsScreen> {
  late int grace;
  late int retention;
  late bool sound;
  late bool vibration;
  late bool simulation;
  late String alarmClearPolicy;
  late String sensitivity;
  late bool falseAlarmReduction;
  late int extensionMaxMs;
  late bool adaptiveSensitivity;
  late int alarmVolume;

  @override
  void initState() {
    super.initState();
    final settings = widget.controller.settings;
    grace = settings.graceSeconds;
    retention = settings.telemetryRetention;
    sound = settings.soundEnabled;
    vibration = settings.vibrationEnabled;
    simulation = settings.simulationMode;
    alarmClearPolicy = settings.alarmClearPolicy;
    sensitivity = settings.sensitivity;
    falseAlarmReduction = settings.falseAlarmReduction;
    extensionMaxMs = settings.extensionMaxMs;
    adaptiveSensitivity = settings.adaptiveSensitivity;
    alarmVolume = settings.alarmVolumePercent;
  }

  Future<void> _save() async {
    final saved = await widget.controller.saveSettings(
      AppSettings(
        onboardingComplete: true,
        graceSeconds: grace.clamp(1, 15),
        soundEnabled: sound,
        vibrationEnabled: vibration,
        telemetryRetention: retention.clamp(50, 1000),
        simulationMode: simulation,
        alarmClearPolicy: alarmClearPolicy,
        sensitivity: sensitivity,
        falseAlarmReduction:
            sensitivity == 'high' ? false : falseAlarmReduction,
        extensionMaxMs: extensionMaxMs,
        adaptiveSensitivity: adaptiveSensitivity,
        alarmVolumePercent: alarmVolume,
      ),
    );
    if (mounted) {
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(
            saved
                ? tr(context, 'Settings saved')
                : tr(context, 'Settings were not changed'),
          ),
        ),
      );
    }
  }

  @override
  Widget build(BuildContext context) {
    return ListView(
      padding: const EdgeInsets.all(20),
      children: [
        Text(tr(context, 'Protection'),
            style: Theme.of(context).textTheme.titleLarge),
        const SizedBox(height: 12),
        Text(tr(context, 'Grace: {n} s', {'n': grace})),
        Slider(
          value: grace.toDouble(),
          min: 1,
          max: 15,
          divisions: 14,
          label: tr(context, '{n} s', {'n': grace}),
          onChanged: (value) => setState(() => grace = value.round()),
        ),
        SwitchListTile(
          contentPadding: EdgeInsets.zero,
          value: sound,
          onChanged: (value) => setState(() => sound = value),
          title: Text(tr(context, 'Alarm sound')),
        ),
        SwitchListTile(
          contentPadding: EdgeInsets.zero,
          value: vibration,
          onChanged: (value) => setState(() => vibration = value),
          title: Text(tr(context, 'Alarm vibration')),
        ),
        Text(tr(context, 'Alarm volume: {n}%', {'n': alarmVolume})),
        Slider(
          key: const Key('alarmVolume'),
          value: alarmVolume.toDouble(),
          min: 30,
          max: 100,
          divisions: 7,
          label: '$alarmVolume%',
          onChanged: (value) => setState(() => alarmVolume = value.round()),
        ),
        const SizedBox(height: 8),
        Text(
          tr(context, 'Sensitivity'),
          style: Theme.of(context).textTheme.titleSmall,
        ),
        SegmentedButton<String>(
          key: const Key('sensitivity'),
          segments: [
            ButtonSegment(value: 'low', label: Text(tr(context, 'Low'))),
            ButtonSegment(value: 'normal', label: Text(tr(context, 'Normal'))),
            ButtonSegment(value: 'high', label: Text(tr(context, 'High'))),
          ],
          selected: {sensitivity},
          onSelectionChanged: (value) => setState(() {
            sensitivity = value.first;
            if (sensitivity == 'high') falseAlarmReduction = false;
          }),
        ),
        Text(
          tr(
            context,
            'High shortens the grace when evidence of a theft is unclear. Low never shortens it.',
          ),
          style: Theme.of(context).textTheme.bodySmall,
        ),
        SwitchListTile(
          key: const Key('falseAlarmReduction'),
          contentPadding: EdgeInsets.zero,
          value: falseAlarmReduction,
          onChanged: sensitivity == 'high'
              ? null
              : (value) => setState(() => falseAlarmReduction = value),
          title: Text(tr(context, 'Reduce false alarms')),
          subtitle: Text(
            tr(
              context,
              'After a stable link flaps, allow up to {n} s more before the alarm. Never longer than 15 s in total.',
              {'n': (extensionMaxMs / 1000).toStringAsFixed(0)},
            ),
          ),
        ),
        if (falseAlarmReduction) ...[
          Text(tr(context, 'Maximum extra time: {n} s',
              {'n': (extensionMaxMs / 1000).toStringAsFixed(1)})),
          Slider(
            value: extensionMaxMs.toDouble(),
            min: 0,
            max: 5000,
            divisions: 10,
            onChanged: (value) =>
                setState(() => extensionMaxMs = value.round()),
          ),
          SwitchListTile(
            key: const Key('adaptiveSensitivity'),
            contentPadding: EdgeInsets.zero,
            value: adaptiveSensitivity,
            onChanged: (value) => setState(() => adaptiveSensitivity = value),
            title: Text(tr(context, 'Learn from my environment')),
            subtitle: Text(
              tr(
                context,
                'Bounded by the maximum above. Alarms are never learned from.',
              ),
            ),
          ),
        ],
        const SizedBox(height: 8),
        Text(
          tr(context, 'When the watch comes back after an alarm'),
          style: Theme.of(context).textTheme.titleSmall,
        ),
        RadioGroup<String>(
          groupValue: alarmClearPolicy,
          onChanged: (value) => setState(
            () => alarmClearPolicy = AlarmClearPolicy.normalize(value),
          ),
          child: Column(
            children: [
              RadioListTile<String>(
                key: const Key('policyRequireAuth'),
                contentPadding: EdgeInsets.zero,
                value: AlarmClearPolicy.requireAuth,
                title: Text(tr(context,
                    'Keep alarming until I authenticate (recommended)')),
                subtitle: Text(
                  tr(context,
                      'Fingerprint or PIN on the phone is the only way to stop a real alarm.'),
                ),
              ),
              RadioListTile<String>(
                key: const Key('policyAutoClear'),
                contentPadding: EdgeInsets.zero,
                value: AlarmClearPolicy.autoClear,
                title: Text(tr(context, 'Stop the alarm automatically')),
                subtitle: Text(
                  tr(context,
                      'Anyone who brings the watch near the phone silences it without authentication.'),
                ),
              ),
            ],
          ),
        ),
        const Divider(height: 32),
        Text(tr(context, 'Diagnostics'),
            style: Theme.of(context).textTheme.titleLarge),
        SwitchListTile(
          contentPadding: EdgeInsets.zero,
          value: simulation,
          onChanged: (value) => setState(() => simulation = value),
          title: Text(tr(context, 'Developer simulation mode')),
          subtitle: Text(tr(context,
              'For testing only. The watch is not monitored in this mode.')),
        ),
        Text(tr(context, 'Keep the last {n} events', {'n': retention})),
        Slider(
          value: retention.toDouble(),
          min: 50,
          max: 1000,
          divisions: 19,
          onChanged: (value) => setState(() => retention = value.round()),
        ),
        const SizedBox(height: 16),
        FilledButton(
            onPressed: _save, child: Text(tr(context, 'Save settings'))),
        const SizedBox(height: 24),
        const Divider(),
        ListTile(
          contentPadding: EdgeInsets.zero,
          leading: const Icon(Icons.info_outline),
          title: Text(tr(context, 'About NearSentry')),
          subtitle: const Text(
            '${AppInfo.displayName} • v${AppInfo.version}',
          ),
          trailing: const Icon(Icons.chevron_right),
          onTap: () {
            Navigator.of(context).push(
              MaterialPageRoute<void>(
                builder: (_) => const AboutScreen(),
              ),
            );
          },
        ),
      ],
    );
  }
}
