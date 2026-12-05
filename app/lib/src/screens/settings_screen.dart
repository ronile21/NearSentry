import 'package:flutter/material.dart';

import '../controllers/protection_controller.dart';
import '../models/sentry_models.dart';
import '../app_info.dart';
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
  }

  Future<void> _save() async {
    await widget.controller.saveSettings(
      AppSettings(
        onboardingComplete: true,
        graceSeconds: grace.clamp(1, 15),
        soundEnabled: sound,
        vibrationEnabled: vibration,
        telemetryRetention: retention.clamp(50, 1000),
        simulationMode: simulation,
        alarmClearPolicy: alarmClearPolicy,
      ),
    );
    if (mounted) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('Settings saved')),
      );
    }
  }

  @override
  Widget build(BuildContext context) {
    return ListView(
      padding: const EdgeInsets.all(20),
      children: [
        Text('Protection', style: Theme.of(context).textTheme.titleLarge),
        const SizedBox(height: 12),
        Text('Grace interval: $grace seconds'),
        Slider(
          value: grace.toDouble(),
          min: 1,
          max: 15,
          divisions: 14,
          label: '$grace s',
          onChanged: (value) => setState(() => grace = value.round()),
        ),
        SwitchListTile(
          contentPadding: EdgeInsets.zero,
          value: sound,
          onChanged: (value) => setState(() => sound = value),
          title: const Text('Alarm sound'),
        ),
        SwitchListTile(
          contentPadding: EdgeInsets.zero,
          value: vibration,
          onChanged: (value) => setState(() => vibration = value),
          title: const Text('Alarm vibration'),
        ),
        const SizedBox(height: 8),
        Text(
          'When the trusted device comes back after a real alarm',
          style: Theme.of(context).textTheme.titleSmall,
        ),
        RadioGroup<String>(
          groupValue: alarmClearPolicy,
          onChanged: (value) => setState(
            () => alarmClearPolicy = AlarmClearPolicy.normalize(value),
          ),
          child: const Column(
            children: [
              RadioListTile<String>(
                key: Key('policyRequireAuth'),
                contentPadding: EdgeInsets.zero,
                value: AlarmClearPolicy.requireAuth,
                title: Text('Keep alarming until I authenticate (recommended)'),
                subtitle: Text(
                  'Fingerprint or PIN on the phone is the only way to stop a real alarm.',
                ),
              ),
              RadioListTile<String>(
                key: Key('policyAutoClear'),
                contentPadding: EdgeInsets.zero,
                value: AlarmClearPolicy.autoClear,
                title: Text('Stop the alarm automatically'),
                subtitle: Text(
                  'Anyone who brings the watch near the phone silences it without authentication.',
                ),
              ),
            ],
          ),
        ),
        const Divider(height: 32),
        Text('Diagnostics', style: Theme.of(context).textTheme.titleLarge),
        SwitchListTile(
          contentPadding: EdgeInsets.zero,
          value: simulation,
          onChanged: (value) => setState(() => simulation = value),
          title: const Text('Developer simulation mode'),
          subtitle: const Text(
            'Clearly separates simulated anchor events from real Garmin monitoring.',
          ),
        ),
        Text('Telemetry retention: $retention events'),
        Slider(
          value: retention.toDouble(),
          min: 50,
          max: 1000,
          divisions: 19,
          onChanged: (value) => setState(() => retention = value.round()),
        ),
        const SizedBox(height: 16),
        FilledButton(onPressed: _save, child: const Text('Save settings')),
        const SizedBox(height: 24),
        const Divider(),
        ListTile(
          contentPadding: EdgeInsets.zero,
          leading: const Icon(Icons.info_outline),
          title: const Text('About'),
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
